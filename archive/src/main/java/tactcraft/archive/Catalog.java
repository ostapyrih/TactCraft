package tactcraft.archive;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.LongSupplier;
import java.util.stream.Stream;

/**
 * The programs that authors keep in their own repositories on GitHub and mark with a topic. Everything that takes time
 * happens in a thread of its own; what has been found and fetched stays on the disk and works without the internet.
 */
public final class Catalog implements AutoCloseable {
    /**
     * @param topic what authors put on their repositories
     * @param only if not empty, no other owners
     * @param hidden owners, and repositories as owner/name
     * @param most bytes that all fetched programs may take
     * @param shelf bytes that those of one archive may take
     */
    public record Settings(String topic, Collection<String> only, Collection<String> hidden, long most, long shelf) { }

    /** The files of a program. @param old whether they are an earlier version, because the new one could not be fetched */
    public record Fetched(Map<String, byte[]> files, boolean old) { }

    private static final String API = "https://api.github.com/search/repositories", RAW = "https://raw.githubusercontent.com/";
    /** Programs that nobody should run, one owner or owner/repository on a line. */
    private static final String BLOCKED = RAW + "ostapyrih/TactCraft/main/blocked-software.txt";
    private static final long REFRESH = 15 * 60_000;
    private static final int PAGE = 100, PAGES = 10, LONGEST_PAGE = 4_000_000, MANIFESTS_AT_ONCE = 150;
    private static final String INDEX = "index.json", SHELVES = "shelves", MANIFEST = "tactcraft.json", STAMP = ".version";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final Path root;
    private final Web web;
    private final LongSupplier clock;
    private final Settings settings;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "TactCraft ender archive");
        thread.setDaemon(true);
        return thread;
    });

    /** What the worker has made ready for others, never changed. */
    private volatile List<Remote> programs = List.of();
    private volatile Map<String, String> broken = Map.of();
    private volatile boolean reached;
    private long next;

    // Only for the worker
    private final Map<String, Known> known = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private final Set<String> blocked = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

    /** What we know of a repository. @param manifest null when it has none */
    private record Known(String owner, String repository, String pushed, int stars, String manifest) { }

    private static final class Index {
        List<Known> repositories = new ArrayList<>();
        List<String> blocked = new ArrayList<>();
    }

    public Catalog(Path root, Web web, LongSupplier clock, Settings settings) {
        this.root = root;
        this.web = web;
        this.clock = clock;
        this.settings = settings;
        run(this::load);
    }

    @Override
    public void close() {
        worker.shutdownNow();
        web.close();
    }

    private void run(Runnable task) {
        try {
            worker.execute(task);
        } catch (RejectedExecutionException e) {
            // closed
        }
    }

    public List<Remote> programs() { return programs; }

    /** @param name of the archive, good for a directory */
    public Shelf shelf(String name) {
        if (!name.matches("[a-z0-9_-]{1,120}")) {
            throw new IllegalArgumentException(name);
        }
        return new Shelf(this, root.resolve(SHELVES).resolve(name));
    }

    /** Whether GitHub answered the last time. */
    public boolean isReached() { return reached; }

    /** Why this repository is not in the list, or null. */
    public String problem(String address) { return broken.get(address.toUpperCase(Locale.ROOT)); }

    /** Looks for new programs, unless it did so a short while ago. Call it when somebody uses an archive. */
    public synchronized void refresh() {
        long now = clock.getAsLong();
        if (now >= next) {
            next = now + REFRESH;
            run(this::search);
        }
    }

    CompletableFuture<Void> refreshed() {
        refresh();
        return later(() -> null);
    }

    private synchronized void notBefore(long time) { next = Math.max(next, time); }

    // ---- The list ----

    private void load() {
        try {
            Files.createDirectories(root);
            // Up to 0.18 all archives had one shelf
            try (Stream<Path> old = Files.list(root)) {
                for (Path directory : (Iterable<Path>) old.filter(d -> d.getFileName().toString().contains("--") && Files.isRegularFile(d.resolve(STAMP)))::iterator) {
                    delete(directory);
                }
            }
            if (Files.exists(root.resolve(INDEX))) {
                Index index = GSON.fromJson(Files.readString(root.resolve(INDEX)), Index.class);
                for (Known k : index.repositories) {
                    if (Remote.isOwner(k.owner) && Remote.isRepository(k.repository) && k.pushed != null) {
                        known.put(k.owner + "/" + k.repository, k);
                    }
                }
                blocked.addAll(index.blocked);
            }
        } catch (IOException | RuntimeException e) {
            known.clear();  // it will be looked for again
        }
        show();
    }

    private void save() {
        Index index = new Index();
        index.repositories.addAll(known.values());
        index.blocked.addAll(blocked);
        try {
            Path fresh = root.resolve(INDEX + ".new");
            Files.writeString(fresh, GSON.toJson(index));
            Files.move(fresh, root.resolve(INDEX), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            // Next time then
        }
    }

    private void search() {
        try {
            Map<String, Known> found = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            int fetched = 0;
            boolean all = false;
            for (int page = 1; page <= PAGES && !all; page++) {
                Web.Reply reply = web.get(URI.create(API + "?q=topic:" + settings.topic + "&sort=updated&per_page=" + PAGE + "&page=" + page), LONGEST_PAGE);
                if (reply.status() != 200) {
                    refused(reply);
                    return;
                }
                JsonObject answer = GSON.fromJson(new String(reply.body(), StandardCharsets.UTF_8), JsonObject.class);
                var items = answer.getAsJsonArray("items");
                for (JsonElement item : items) {
                    JsonObject repository = item.getAsJsonObject();
                    String[] address = repository.get("full_name").getAsString().split("/");
                    JsonElement pushed = repository.get("pushed_at");
                    if (address.length != 2 || !Remote.isOwner(address[0]) || !Remote.isRepository(address[1]) || pushed == null || pushed.isJsonNull()) {
                        continue;
                    }
                    int stars = repository.get("stargazers_count").getAsInt();
                    String key = address[0] + "/" + address[1];
                    Known before = known.get(key);
                    if (before != null && before.pushed.equals(pushed.getAsString())) {
                        found.put(key, new Known(address[0], address[1], before.pushed, stars, before.manifest));
                    } else if (!isAllowed(address[0], address[1])) {
                        continue;
                    } else if (fetched++ < MANIFESTS_AT_ONCE) {
                        Web.Reply manifest = web.get(raw(address[0], address[1], MANIFEST), Remote.LONGEST_MANIFEST);
                        if (manifest.status() == 200 || manifest.status() == 404) {
                            found.put(key, new Known(address[0], address[1], pushed.getAsString(), stars,
                                    manifest.status() == 404 ? null : new String(manifest.body(), StandardCharsets.UTF_8)));
                        } else {
                            known.putAll(found);
                            save();
                            show();
                            refused(manifest);
                            return;
                        }
                    } else if (before != null) {
                        found.put(key, before);  // the new version next time
                    }
                }
                all = items.size() < PAGE;
            }
            known.clear();
            known.putAll(found);
            Web.Reply list = web.get(URI.create(BLOCKED), LONGEST_PAGE);
            if (list.status() == 200) {
                blocked.clear();
                new String(list.body(), StandardCharsets.UTF_8).lines().map(String::strip).filter(l -> !l.isEmpty() && !l.startsWith("#")).forEach(blocked::add);
            }
            reached = true;
            save();
            show();
        } catch (IOException | JsonParseException | IllegalStateException | NullPointerException | UnsupportedOperationException e) {
            reached = false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** GitHub says when to come again, if we ask too often. */
    private void refused(Web.Reply reply) {
        reached = false;
        long now = clock.getAsLong();
        String after = reply.headers().get("retry-after"), reset = "0".equals(reply.headers().get("x-ratelimit-remaining")) ? reply.headers().get("x-ratelimit-reset") : null;
        if (after != null && after.matches("\\d{1,6}")) {
            notBefore(now + Long.parseLong(after) * 1000);
        } else if (reset != null && reset.matches("\\d{1,11}")) {
            notBefore(Math.min(Long.parseLong(reset) * 1000, now + 24 * 3_600_000L));
        }
    }

    private boolean isAllowed(String owner, String repository) {
        String address = owner + "/" + repository;
        return (settings.only.isEmpty() || settings.only.stream().anyMatch(owner::equalsIgnoreCase))
                && settings.hidden.stream().noneMatch(h -> h.equalsIgnoreCase(owner) || h.equalsIgnoreCase(address))
                && !blocked.contains(owner) && !blocked.contains(address);
    }

    private void show() {
        List<Remote> good = new ArrayList<>();
        Map<String, String> bad = new HashMap<>();
        for (Known k : known.values()) {
            if (!isAllowed(k.owner, k.repository)) {
                continue;
            }
            try {
                if (k.manifest == null) {
                    throw new Remote.Broken("it has no tactcraft.json");
                }
                good.add(Remote.read(k.owner, k.repository, k.pushed, k.stars, Instant.parse(k.pushed).toEpochMilli(), k.manifest));
            } catch (Remote.Broken e) {
                bad.put((k.owner + "/" + k.repository).toUpperCase(Locale.ROOT), e.getMessage());
            } catch (DateTimeParseException e) {
                // not from GitHub
            }
        }
        good.sort(Comparator.comparing((Remote r) -> r.program().name()).thenComparing(Remote::address));
        programs = List.copyOf(good);
        broken = Map.copyOf(bad);
    }

    /** Only from parts that have been checked. */
    private static URI raw(String owner, String repository, String path) { return URI.create(RAW + owner + "/" + repository + "/HEAD/" + path); }

    // ---- Repositories, for REPO ----

    /** @param sha as Git counts a file, see {@link RepoSession#blob} */
    record Source(String path, int size, String sha) { }

    /**
     * What a repository has now.
     *
     * @param files beside its tactcraft.json or in the folder that it names, those that DOS can have, with their names there
     * @param folder with a / at its end, or empty
     * @param name of the program, null in a repository made by hand
     * @param kind as in {@link Remote}, or null
     */
    record Snapshot(String address, String commit, String folder, String name, String kind, Map<String, Source> files) { }

    CompletableFuture<Snapshot> snapshot(String wanted) {
        return later(() -> {
            JsonObject repository = api("/repos/" + checked(wanted));
            String address = checked(repository.get("full_name").getAsString());  // as its owner writes it
            boolean ours = false;
            for (JsonElement topic : repository.getAsJsonArray("topics")) {
                ours |= topic.getAsString().equals(settings.topic);
            }
            if (!ours) {
                throw new Publisher.Problem("It does not have the topic " + settings.topic + ".");
            }
            JsonObject commit = api("/repos/" + address + "/commits/HEAD");
            String sha = commit.get("sha").getAsString(), tree = commit.getAsJsonObject("commit").getAsJsonObject("tree").get("sha").getAsString();
            if (!(sha + tree).matches("[0-9a-f]{80}")) {
                throw new IOException("strange numbers");
            }
            Web.Reply manifest = web.get(at(address, sha, MANIFEST), Remote.LONGEST_MANIFEST);
            JsonObject json = manifest.status() == 200 ? GSON.fromJson(new String(manifest.body(), StandardCharsets.UTF_8), JsonObject.class) : null;
            String folder = json == null ? "" : Remote.folder(json), kind = json == null ? null : Remote.kind(json);
            String program = kind == null || !json.has("name") ? null : json.get("name").getAsString().toUpperCase(Locale.ROOT);
            if (json == null || !Remote.isFolder(folder) || kind != null && !Program.isName(program)) {
                throw new Publisher.Problem("It has no good tactcraft.json.");
            }
            folder = folder.isEmpty() ? "" : folder + "/";
            Map<String, Source> files = new TreeMap<>();
            long size = 0;
            for (JsonElement each : api("/repos/" + address + "/git/trees/" + tree + "?recursive=1").getAsJsonArray("tree")) {
                JsonObject file = each.getAsJsonObject();
                String path = file.get("path").getAsString();
                boolean source = kind != null && path.startsWith(Remote.SOURCE + "/");
                if (!file.get("type").getAsString().equals("blob") || !source && !path.startsWith(folder) || !GitHub.isPath(path)) {
                    continue;
                }
                String name = path.substring(source ? Remote.SOURCE.length() + 1 : folder.length()).toUpperCase(Locale.ROOT);
                if (name.indexOf('/') < 0 && !RepoSession.isOurs(name) && files.putIfAbsent(name, new Source(path, file.get("size").getAsInt(), file.get("sha").getAsString())) == null) {
                    size += file.get("size").getAsLong();
                }
            }
            if (files.size() > RepoSession.MOST_FILES || size > Library.LARGEST_PROGRAM) {
                throw new Publisher.Problem("It has too many files, or they are too big.");
            }
            return new Snapshot(address, sha, folder, program, kind, files);
        });
    }

    CompletableFuture<byte[]> content(Snapshot from, Source file, Path shelf) {
        return later(() -> {
            Map<String, byte[]> kept = kept(place(shelf, from.address.substring(0, from.address.indexOf('/')), from.address.substring(from.address.indexOf('/') + 1)));
            byte[] same = kept == null || !file.path.startsWith(from.folder) ? null : kept.get(file.path.substring(from.folder.length()).toUpperCase(Locale.ROOT));
            if (same != null && RepoSession.blob(same).equals(file.sha)) {
                return same;
            }
            Web.Reply reply = web.get(at(from.address, from.commit, file.path), Library.LARGEST_PROGRAM);
            if (reply.status() != 200 || !RepoSession.blob(reply.body()).equals(file.sha)) {
                throw new IOException("no " + file.path);
            }
            return reply.body();
        });
    }

    /** The last commits, a line for each. */
    CompletableFuture<List<String>> history(String address) {
        return later(() -> {
            List<String> lines = new ArrayList<>();
            for (JsonElement each : GSON.fromJson(apiText("/repos/" + checked(address) + "/commits?per_page=10"), com.google.gson.JsonArray.class)) {
                JsonObject commit = each.getAsJsonObject().getAsJsonObject("commit"), author = commit.getAsJsonObject("author");
                String line = author.get("date").getAsString().substring(0, 10) + "  " + String.format("%-16.15s", author.get("name").getAsString())
                        + commit.get("message").getAsString().lines().findFirst().orElse("");
                lines.add(GitHub.plain(line, 79));
            }
            return lines;
        });
    }

    private String checked(String address) {
        if (!GitHub.isAddress(address)) {
            throw new Publisher.Problem("Write it as OWNER/NAME.");
        }
        if (!isAllowed(address.substring(0, address.indexOf('/')), address.substring(address.indexOf('/') + 1))) {
            throw new Publisher.Problem("This archive does not show it.");
        }
        return address;
    }

    private JsonObject api(String path) throws IOException, InterruptedException { return GSON.fromJson(apiText(path), JsonObject.class); }

    private String apiText(String path) throws IOException, InterruptedException {
        Web.Reply reply = web.get(URI.create("https://api.github.com" + path), LONGEST_PAGE);
        if (reply.status() == 404) {
            throw new Publisher.Problem("There is no such repository.");
        }
        if (reply.status() == 403 || reply.status() == 429) {
            throw new Publisher.Problem("GitHub has had too many questions from this server. Try again within the hour.");
        }
        if (reply.status() != 200) {
            throw new IOException("GitHub answers " + reply.status());
        }
        return new String(reply.body(), StandardCharsets.UTF_8);
    }

    private static URI at(String address, String commit, String path) { return URI.create(RAW + address + "/" + commit + "/" + path); }

    private <T> CompletableFuture<T> later(java.util.concurrent.Callable<T> task) {
        CompletableFuture<T> result = new CompletableFuture<>();
        try {
            worker.execute(() -> {
                try {
                    result.complete(task.call());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    result.completeExceptionally(e);
                } catch (Exception e) {
                    result.completeExceptionally(e);
                }
            });
        } catch (RejectedExecutionException e) {
            result.completeExceptionally(e);
        }
        return result;
    }

    // ---- Files ----

    CompletableFuture<Fetched> fetch(Remote program, Path shelf) { return later(() -> take(program, shelf)); }

    void clear(Path shelf) {
        run(() -> {
            if (!Files.isDirectory(shelf)) {
                return;
            }
            try (Stream<Path> programs = Files.list(shelf)) {
                for (Path directory : (Iterable<Path>) programs::iterator) {
                    delete(directory);
                }
                Files.delete(shelf);
            } catch (IOException e) {
                // The oldest go anyway when there is no room
            }
        });
    }

    /** GitHub does not tell capital letters apart, a disk may. */
    private static Path place(Path shelf, String owner, String repository) { return shelf.resolve((owner + "--" + repository).toLowerCase(Locale.ROOT)); }

    private Fetched take(Remote program, Path shelf) throws IOException, InterruptedException {
        Path directory = place(shelf, program.owner(), program.repository());
        String stamp = program.pushed() + "\n" + String.join("\n", new TreeMap<>(program.paths()).values());
        Map<String, byte[]> kept = kept(directory);
        if (kept != null && Files.readString(directory.resolve(STAMP)).equals(stamp)) {
            Files.setLastModifiedTime(directory.resolve(STAMP), FileTime.fromMillis(clock.getAsLong()));
            return new Fetched(kept, false);
        }
        Map<String, byte[]> files = new TreeMap<>();
        try {
            int left = Library.LARGEST_PROGRAM;
            for (var file : program.paths().entrySet()) {
                Web.Reply reply = web.get(raw(program.owner(), program.repository(), file.getValue()), left);
                if (reply.status() != 200) {
                    throw new IOException("no " + file.getValue() + ": " + reply.status());
                }
                left -= reply.body().length;
                files.put(file.getKey(), reply.body());
            }
        } catch (IOException e) {
            if (kept != null) {
                return new Fetched(kept, true);
            }
            throw e;
        }
        try {
            keep(shelf, directory, files, stamp);
        } catch (IOException e) {
            // A full disk is no reason not to give it
        }
        return new Fetched(files, false);
    }

    /** Null when it is not here, or not completely. The stamp is written last. */
    private static Map<String, byte[]> kept(Path directory) {
        if (!Files.isRegularFile(directory.resolve(STAMP))) {
            return null;
        }
        Map<String, byte[]> files = new TreeMap<>();
        try (Stream<Path> all = Files.list(directory)) {
            for (Path file : (Iterable<Path>) all::iterator) {
                if (Program.isFileName(file.getFileName().toString())) {
                    files.put(file.getFileName().toString(), Files.readAllBytes(file));
                }
            }
        } catch (IOException e) {
            return null;
        }
        return files.isEmpty() ? null : files;
    }

    private void keep(Path shelf, Path directory, Map<String, byte[]> files, String stamp) throws IOException {
        long size = files.values().stream().mapToLong(f -> f.length).sum();
        delete(directory);
        Files.createDirectories(shelf);
        makeRoom(shelf, size, settings.shelf);
        makeRoom(root.resolve(SHELVES), size, settings.most);
        Files.createDirectories(directory);
        for (var file : files.entrySet()) {
            Files.write(directory.resolve(file.getKey()), file.getValue());
        }
        Files.writeString(directory.resolve(STAMP), stamp);
        Files.setLastModifiedTime(directory.resolve(STAMP), FileTime.fromMillis(clock.getAsLong()));
    }

    /** Drops what nobody has asked for the longest. */
    private static void makeRoom(Path where, long size, long most) throws IOException {
        record Old(Path directory, long used, long size) { }
        List<Old> all = new ArrayList<>();
        try (Stream<Path> directories = Files.walk(where, 2)) {
            for (Path directory : (Iterable<Path>) directories.filter(d -> d.getFileName().toString().contains("--") && Files.isDirectory(d))::iterator) {
                long bytes = 0;
                try (Stream<Path> files = Files.list(directory)) {
                    for (Path file : (Iterable<Path>) files::iterator) {
                        bytes += Files.size(file);
                    }
                }
                Path stamp = directory.resolve(STAMP);
                all.add(new Old(directory, Files.exists(stamp) ? Files.getLastModifiedTime(stamp).toMillis() : 0, bytes));
            }
        }
        all.sort(Comparator.comparingLong(Old::used));
        long total = size + all.stream().mapToLong(Old::size).sum();
        for (Old old : all) {
            if (total <= most) {
                return;
            }
            delete(old.directory);
            total -= old.size;
        }
    }

    private static void delete(Path directory) throws IOException { Library.delete(directory); }
}
