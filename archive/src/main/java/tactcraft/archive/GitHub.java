package tactcraft.archive;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Does the work of a {@link Publisher} on the real computer of the player. Their key is in a file there and goes to
 * nobody but GitHub. Everything blocks, one call at a time.
 */
public final class GitHub {
    /** Of the GitHub App "TactCraft". Neither is a secret. */
    public static final String CLIENT = "Iv23liM4fj8RAUl4Gb3P", INSTALL = "https://github.com/apps/tactcraft/installations/new";
    public static final String TOPIC = "tactcraft-software";
    private static final String API = "https://api.github.com", LOGIN = "https://github.com/login/", MANIFEST = "tactcraft.json";
    private static final int MOST_PATHS = 2 * Library.MOST_FILES;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** What the player types at the address. */
    public record Code(String code, String address) { }

    private static final class Key {
        String login, access, refresh;
        /** Milliseconds since 1970, 0 for never. */
        long expires;
    }

    @FunctionalInterface
    public interface Sleep {
        void pause(long milliseconds) throws InterruptedException;
    }

    private final Http http;
    private final Path file;
    private final LongSupplier clock;
    private final Sleep sleep;
    private Key key;

    /** @param file where the key is kept */
    public GitHub(Http http, Path file, LongSupplier clock, Sleep sleep) {
        this.http = http;
        this.file = file;
        this.clock = clock;
        this.sleep = sleep;
        try {
            if (Files.exists(file)) {
                key = GSON.fromJson(Files.readString(file), Key.class);
            }
        } catch (IOException | JsonParseException e) {
            key = null;  // they log in again
        }
        if (key != null && (key.login == null || key.access == null)) {
            key = null;
        }
    }

    /** Their name on GitHub, or null. */
    public synchronized String login() { return key == null ? null : key.login; }

    // ---- The key ----

    private void save() throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        Path fresh = file.resolveSibling(file.getFileName() + ".new");
        Files.deleteIfExists(fresh);
        try {
            Files.createFile(fresh, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        } catch (UnsupportedOperationException e) {
            Files.createFile(fresh);  // Windows keeps other people out of a home directory
        }
        Files.writeString(fresh, GSON.toJson(key), StandardOpenOption.WRITE);
        Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING);
    }

    public synchronized void logout() throws IOException {
        key = null;
        Files.deleteIfExists(file);
    }

    /** Whether the key still opens GitHub. The answer is their name, or null when they have to log in again. */
    public synchronized String check() throws IOException, InterruptedException {
        try {
            renew();
        } catch (Publisher.Problem e) {
            return null;
        }
        Http.Answer answer = send("GET", "/user", null);
        if (answer.status() == 401) {
            logout();
            return null;
        }
        String login = text(good(answer, "GitHub does not say who you are"), "login");
        if (login != null && !login.equals(key.login)) {
            key.login = login;
            save();
        }
        return login;
    }

    /**
     * Waits until the player has let us in. The answer is their name.
     *
     * @param show gets the code to type
     */
    public synchronized String login(Consumer<Code> show, BooleanSupplier stopped) throws IOException, InterruptedException {
        JsonObject begun = form("device/code", Map.of("client_id", CLIENT));
        String device = text(begun, "device_code"), address = text(begun, "verification_uri");
        if (device == null || address == null || !address.startsWith("https://github.com/")) {
            throw new Publisher.Problem("GitHub does not let anybody log in now.");
        }
        show.accept(new Code(text(begun, "user_code"), address));
        long interval = Math.max(5, number(begun, "interval", 5)), end = clock.getAsLong() + number(begun, "expires_in", 900) * 1000;
        while (clock.getAsLong() < end) {
            for (long i = 0; i < interval * 4; i++) {
                if (stopped.getAsBoolean()) {
                    throw new Publisher.Problem("You stopped it.");
                }
                sleep.pause(250);
            }
            JsonObject answer = form("oauth/access_token", Map.of("client_id", CLIENT, "device_code", device,
                    "grant_type", "urn:ietf:params:oauth:grant-type:device_code"));
            if (text(answer, "access_token") != null) {
                Key fresh = read(answer);
                key = fresh;
                try {
                    fresh.login = text(call("GET", "/user", null, "GitHub does not say who you are."), "login");
                } finally {
                    if (fresh.login == null) {
                        key = null;
                    }
                }
                if (key == null) {
                    throw new Publisher.Problem("GitHub does not say who you are.");
                }
                save();
                return key.login;
            }
            String error = String.valueOf(text(answer, "error"));
            switch (error) {
                case "authorization_pending" -> { }
                case "slow_down" -> interval += 5;
                case "access_denied" -> throw new Publisher.Problem("You said no at GitHub.");
                default -> throw new Publisher.Problem("GitHub says " + plain(error, 40) + ".");
            }
        }
        throw new Publisher.Problem("The code is too old now. Try again.");
    }

    private Key read(JsonObject answer) {
        Key result = new Key();
        result.access = text(answer, "access_token");
        result.refresh = text(answer, "refresh_token");
        long lasts = number(answer, "expires_in", 0);
        result.expires = lasts == 0 ? 0 : clock.getAsLong() + lasts * 1000;
        return result;
    }

    /** Makes sure that the key is good for some minutes. */
    private void renew() throws IOException, InterruptedException {
        if (key == null) {
            throw new Publisher.Problem("Log in first: REPO LOGIN");
        }
        if (key.expires == 0 || clock.getAsLong() < key.expires - 5 * 60_000) {
            return;
        }
        JsonObject answer = key.refresh == null ? new JsonObject()
                : form("oauth/access_token", Map.of("client_id", CLIENT, "grant_type", "refresh_token", "refresh_token", key.refresh));
        if (text(answer, "access_token") == null) {
            logout();
            throw new Publisher.Problem("Your login is too old. Again: REPO LOGIN");
        }
        String login = key.login;
        key = read(answer);
        key.login = login;
        save();
    }

    private JsonObject form(String path, Map<String, String> fields) throws IOException, InterruptedException {
        StringBuilder body = new StringBuilder();
        fields.forEach((name, value) -> body.append(body.isEmpty() ? "" : "&").append(name).append('=').append(URLEncoder.encode(value, StandardCharsets.UTF_8)));
        Http.Answer answer = http.send(new Http.Request("POST", URI.create(LOGIN + path),
                Map.of("Accept", "application/json", "Content-Type", "application/x-www-form-urlencoded"), body.toString()));
        if (answer.status() >= 500) {
            throw new IOException("GitHub answers " + answer.status());
        }
        return object(answer.body());
    }

    // ---- Repositories ----

    /** Makes a repository. The answer is as {@link Publisher.Create} wants it. */
    public synchronized String create(Publisher.Create task) throws IOException, InterruptedException {
        if (!Remote.isRepository(task.repository()) || !Program.isName(task.name()) || !Program.isText(task.title(), Program.TITLE_LENGTH)
                || !Program.isText(task.needs(), Program.NEEDS_LENGTH) || !task.kind().equals(Remote.GAME) && !task.kind().equals(Remote.PROGRAM)) {
            throw new Publisher.Problem("That name is not allowed.");
        }
        renew();
        JsonObject wanted = new JsonObject();
        wanted.addProperty("name", task.repository());
        wanted.addProperty("description", task.title());
        wanted.addProperty("private", false);
        wanted.addProperty("auto_init", true);
        Http.Answer answer = send("POST", "/user/repos", wanted);
        if (answer.status() == 422) {
            throw new Publisher.Problem("You have a repository with this name already.");
        }
        if (answer.status() == 403 || answer.status() == 404) {
            throw new NotInstalled();
        }
        JsonObject made = good(answer, "GitHub did not make it");
        String address = text(made, "full_name");
        if (address == null || !isAddress(address)) {
            throw new Publisher.Problem("GitHub did not make it.");
        }
        JsonObject manifest = new JsonObject();
        manifest.addProperty("name", task.name());
        manifest.addProperty("title", task.title());
        manifest.addProperty("needs", task.needs());
        manifest.addProperty("kind", task.kind());
        manifest.addProperty("version", "0");
        manifest.add("files", new JsonArray());
        JsonObject file = new JsonObject();
        file.addProperty("message", "Add " + MANIFEST);
        file.addProperty("content", Base64.getEncoder().encodeToString((GSON.toJson(manifest) + "\n").getBytes(StandardCharsets.UTF_8)));
        JsonObject put = call("PUT", "/repos/" + address + "/contents/" + MANIFEST, file, "The repository is there, but it cannot be written");
        JsonObject topics = new JsonObject();
        JsonArray names = new JsonArray();
        names.add(TOPIC);
        topics.add("names", names);
        call("PUT", "/repos/" + address + "/topics", topics, "The repository is there, but without the topic " + TOPIC);
        return address + " " + sha(put.getAsJsonObject("commit"));
    }

    /** The app of the mod may not do this yet: the player has to install it. */
    public static final class NotInstalled extends RuntimeException { }

    /** One commit with everything, or nothing at all. The answer is its number. */
    public synchronized String commit(Publisher.Commit task) throws IOException, InterruptedException {
        if (!isAddress(task.address()) || !task.base().matches("[0-9a-f]{40}") || !Program.isText(task.message(), 200)
                || task.files().size() + task.deleted().size() > MOST_PATHS || !task.files().keySet().stream().allMatch(GitHub::isPath)
                || !task.deleted().stream().allMatch(GitHub::isPath)
                || task.files().values().stream().mapToLong(f -> f.length).sum() > Library.LARGEST_PROGRAM) {
            throw new Publisher.Problem("That is not allowed.");
        }
        renew();
        String repository = "/repos/" + task.address();
        String branch = text(call("GET", repository, null, "There is no such repository"), "default_branch");
        String ref = "/git/refs/heads/" + branch;
        if (branch == null || !branch.matches("[A-Za-z0-9._/-]{1,100}") || branch.contains("..")) {
            throw new Publisher.Problem("Its branch has a strange name.");
        }
        JsonObject head = call("GET", repository + "/git/ref/heads/" + branch, null, "It has no commits yet").getAsJsonObject("object");
        if (!task.base().equals(sha(head))) {
            throw new Publisher.Problem("There is a newer version on GitHub. First: REPO PULL");
        }
        JsonObject before = call("GET", repository + "/git/commits/" + task.base(), null, "It cannot be read");
        JsonArray tree = new JsonArray();
        for (var file : task.files().entrySet()) {
            tree.add(entry(file.getKey(), blob(repository, file.getValue())));
        }
        task.deleted().forEach(path -> tree.add(entry(path, null)));
        tree.add(entry(MANIFEST, blob(repository, manifest(repository, task).getBytes(StandardCharsets.UTF_8))));
        JsonObject wanted = new JsonObject();
        wanted.addProperty("base_tree", sha(before.getAsJsonObject("tree")));
        wanted.add("tree", tree);
        String made = sha(call("POST", repository + "/git/trees", wanted, "The files were not taken"));
        JsonObject commit = new JsonObject();
        commit.addProperty("message", task.message());
        commit.addProperty("tree", made);
        JsonArray parents = new JsonArray();
        parents.add(task.base());
        commit.add("parents", parents);
        String number = sha(call("POST", repository + "/git/commits", commit, "The commit was not taken"));
        JsonObject move = new JsonObject();
        move.addProperty("sha", number);
        move.addProperty("force", false);
        Http.Answer moved = send("PATCH", repository + ref, move);
        if (moved.status() == 422) {
            throw new Publisher.Problem("There is a newer version on GitHub. First: REPO PULL");
        }
        good(moved, "The commit was not taken");
        return number;
    }

    /** What tactcraft.json says after this commit. Fields that we do not know stay. */
    private String manifest(String repository, Publisher.Commit task) throws IOException, InterruptedException {
        Http.Answer answer = send("GET", repository + "/contents/" + MANIFEST + "?ref=" + task.base(), null);
        if (answer.status() == 404) {
            throw new Publisher.Problem("It has no " + MANIFEST + ".");
        }
        String content = text(good(answer, "It cannot be read"), "content");
        JsonObject manifest = object(content == null ? "" : new String(Base64.getMimeDecoder().decode(content), StandardCharsets.UTF_8));
        String folder = Remote.folder(manifest);
        String start = folder.isEmpty() ? "" : folder + "/";
        Map<String, String> names = new LinkedHashMap<>();
        JsonElement files = manifest.get("files");
        if (files != null && files.isJsonArray()) {
            files.getAsJsonArray().forEach(f -> names.put(f.getAsString().toUpperCase(Locale.ROOT), f.getAsString()));
        } else if (files != null && files.isJsonObject()) {
            files.getAsJsonObject().keySet().forEach(f -> names.put(f.toUpperCase(Locale.ROOT), f));
        }
        // A file that is new in the directory is new in the list. One that its author has left out stays out.
        Set<String> old = paths(repository, task.base());
        for (String path : task.files().keySet()) {
            if (path.startsWith(start) && path.indexOf('/', start.length()) < 0 && !old.contains(path)) {
                names.putIfAbsent(path.substring(start.length()).toUpperCase(Locale.ROOT), path.substring(start.length()));
            }
        }
        task.deleted().stream().filter(p -> p.startsWith(start)).forEach(p -> names.remove(p.substring(start.length()).toUpperCase(Locale.ROOT)));
        JsonArray list = new JsonArray();
        names.values().forEach(list::add);
        manifest.add("files", list);
        String version = text(manifest, "version");
        if (version != null && version.matches("\\d{1,8}")) {
            manifest.addProperty("version", String.valueOf(Integer.parseInt(version) + 1));
        }
        return GSON.toJson(manifest) + "\n";
    }

    private Set<String> paths(String repository, String commit) throws IOException, InterruptedException {
        Set<String> result = new java.util.HashSet<>();
        for (JsonElement entry : call("GET", repository + "/git/trees/" + commit + "?recursive=1", null, "It cannot be read").getAsJsonArray("tree")) {
            result.add(text(entry.getAsJsonObject(), "path"));
        }
        return result;
    }

    private String blob(String repository, byte[] content) throws IOException, InterruptedException {
        JsonObject blob = new JsonObject();
        blob.addProperty("content", Base64.getEncoder().encodeToString(content));
        blob.addProperty("encoding", "base64");
        return sha(call("POST", repository + "/git/blobs", blob, "The files were not taken"));
    }

    private static JsonObject entry(String path, String sha) {
        JsonObject entry = new JsonObject();
        entry.addProperty("path", path);
        entry.addProperty("mode", "100644");
        entry.addProperty("type", "blob");
        if (sha == null) {
            entry.add("sha", JsonNull.INSTANCE);
        } else {
            entry.addProperty("sha", sha);
        }
        return entry;
    }

    // ---- Words ----

    static boolean isAddress(String address) {
        String[] parts = address.split("/", -1);
        return parts.length == 2 && Remote.isOwner(parts[0]) && Remote.isRepository(parts[1]) && !parts[1].startsWith(".");
    }

    /** A file for DOS in a plain directory. */
    static boolean isPath(String path) {
        int slash = path.lastIndexOf('/');
        return slash != 0 && Program.isFileName(path.substring(slash + 1).toUpperCase(Locale.ROOT)) && Remote.isFolder(slash < 0 ? "" : path.substring(0, slash));
    }

    /** As text for DOS. */
    static String plain(String text, int longest) {
        String clean = text.replaceAll("[^ -~]", "?");
        return clean.substring(0, Math.min(clean.length(), longest));
    }

    private JsonObject call(String method, String path, JsonObject body, String problem) throws IOException, InterruptedException {
        return good(send(method, path, body), problem);
    }

    private Http.Answer send(String method, String path, JsonObject body) throws IOException, InterruptedException {
        return http.send(new Http.Request(method, URI.create(API + path), Map.of("Accept", "application/vnd.github+json",
                "X-GitHub-Api-Version", "2022-11-28", "Authorization", "Bearer " + key.access), body == null ? null : body.toString()));
    }

    private JsonObject good(Http.Answer answer, String problem) throws IOException {
        int status = answer.status();
        if (status >= 200 && status < 300) {
            return object(answer.body());
        }
        if (status == 401) {
            logout();
            throw new Publisher.Problem("GitHub does not know you any more. Again: REPO LOGIN");
        }
        if (status == 403 || status == 404) {
            throw new Publisher.Problem(problem + ", or it is not yours, or the app TactCraft may not write to it.");
        }
        throw new Publisher.Problem(problem + " (GitHub answers " + status + ").");
    }

    private static JsonObject object(String text) throws IOException {
        try {
            JsonObject result = GSON.fromJson(text, JsonObject.class);
            return result == null ? new JsonObject() : result;
        } catch (JsonParseException e) {
            throw new IOException("GitHub answers strangely", e);
        }
    }

    private static String text(JsonObject json, String field) {
        JsonElement value = json.get(field);
        return value == null || !value.isJsonPrimitive() ? null : value.getAsString();
    }

    private static long number(JsonObject json, String field, long missing) {
        String value = text(json, field);
        return value != null && value.matches("\\d{1,10}") ? Long.parseLong(value) : missing;
    }

    private static String sha(JsonObject json) throws IOException {
        String sha = json == null ? null : text(json, "sha");
        if (sha == null || !sha.matches("[0-9a-f]{40}")) {
            throw new IOException("GitHub answers strangely");
        }
        return sha;
    }
}
