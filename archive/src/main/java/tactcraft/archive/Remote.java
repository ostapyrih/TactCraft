package tactcraft.archive;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * A program in its author's own repository on GitHub.
 *
 * @param pushed when somebody last pushed to it, as GitHub writes it
 * @param program its author is the owner of the repository, whatever the manifest says; unknown sizes are 0
 * @param version in the author's own way of counting
 * @param paths where each file is in the repository
 */
public record Remote(String owner, String repository, String pushed, int stars, Program program, String version, String licence, Map<String, String> paths) {
    static final int LONGEST_MANIFEST = 20_000;
    private static final Gson GSON = new Gson();
    private static final String PART = "[A-Za-z0-9_][A-Za-z0-9._-]*";

    public Remote {
        paths = Map.copyOf(paths);
    }

    public String address() { return owner + "/" + repository; }

    static boolean isOwner(String text) { return text.matches("[A-Za-z0-9][A-Za-z0-9-]{0,38}"); }

    static boolean isRepository(String text) { return text.matches("[A-Za-z0-9._-]{1,100}") && !text.endsWith("."); }

    /** Empty for the root. */
    static boolean isFolder(String text) { return text.isEmpty() || text.matches(PART + "(/" + PART + "){0,5}"); }

    /** Where REPO puts what people run and what they change. Repositories made by hand have a "folder" instead of a "kind". */
    static final String READY = "dist", SOURCE = "src", GAME = "game", PROGRAM = "program";

    /** @return null when somebody has made the repository by hand */
    static String kind(JsonObject manifest) {
        String kind = text(manifest, "kind", "");
        return kind.equals(GAME) || kind.equals(PROGRAM) ? kind : null;
    }

    static String folder(JsonObject manifest) { return kind(manifest) != null ? READY : text(manifest, "folder", ""); }

    /** What is wrong with a manifest, in words for its author. */
    static final class Broken extends Exception {
        Broken(String reason) { super(reason); }
    }

    /** Reads tactcraft.json of a repository. */
    static Remote read(String owner, String repository, String pushed, int stars, long changed, String manifest) throws Broken {
        JsonObject json;
        try {
            json = GSON.fromJson(manifest, JsonObject.class);
        } catch (JsonParseException e) {
            throw new Broken("tactcraft.json is not JSON");
        }
        if (json == null) {
            throw new Broken("tactcraft.json is empty");
        }
        String name = text(json, "name", "").toUpperCase(Locale.ROOT);
        if (!Program.isName(name)) {
            throw new Broken("name: up to 8 letters, digits, - and _");
        }
        String title = text(json, "title", ""), needs = text(json, "needs", "XT");
        if (!Program.isText(title, Program.TITLE_LENGTH)) {
            throw new Broken("title: 1 to " + Program.TITLE_LENGTH + " plain English letters");
        }
        if (!Program.isText(needs, Program.NEEDS_LENGTH)) {
            throw new Broken("needs: 1 to " + Program.NEEDS_LENGTH + " plain English letters");
        }
        String version = text(json, "version", "1"), licence = text(json, "license", "not said");
        if (!Program.isText(version, 10) || !Program.isText(licence, 30)) {
            throw new Broken("version or license is too long or has strange letters");
        }
        String folder = folder(json);
        if (!isFolder(folder)) {
            throw new Broken("folder: like dist or build/dos");
        }
        Map<String, Integer> sizes = new TreeMap<>();
        Map<String, String> paths = new LinkedHashMap<>();
        for (var file : files(json).entrySet()) {
            String dos = file.getKey().toUpperCase(Locale.ROOT);
            if (!Program.isFileName(dos) || sizes.put(dos, file.getValue()) != null) {
                throw new Broken("files: names like GAME.COM, each once");
            }
            paths.put(dos, (folder.isEmpty() ? "" : folder + "/") + file.getKey());
        }
        if (sizes.isEmpty() || sizes.size() > Library.MOST_FILES) {
            throw new Broken("files: 1 to " + Library.MOST_FILES + " names");
        }
        Program program = new Program(name, title, owner.substring(0, Math.min(owner.length(), Program.AUTHOR_LENGTH)), needs, 1, changed, sizes);
        if (program.size() > Library.LARGEST_PROGRAM) {
            throw new Broken("files: more than " + Library.LARGEST_PROGRAM + " bytes");
        }
        return new Remote(owner, repository, pushed, stars, program, version, licence, paths);
    }

    private static String text(JsonObject json, String field, String missing) {
        JsonElement value = json.get(field);
        return value != null && value.isJsonPrimitive() ? value.getAsString().strip() : missing;
    }

    /** A list of names, or an object with their sizes as the archive itself writes it. */
    private static Map<String, Integer> files(JsonObject json) throws Broken {
        Map<String, Integer> result = new LinkedHashMap<>();
        JsonElement files = json.get("files");
        try {
            if (files != null && files.isJsonArray()) {
                for (JsonElement file : files.getAsJsonArray()) {
                    if (result.put(file.getAsString(), 0) != null) {
                        throw new Broken("files: a name is there twice");
                    }
                }
            } else if (files != null && files.isJsonObject()) {
                for (var file : files.getAsJsonObject().entrySet()) {
                    result.put(file.getKey(), Math.clamp(file.getValue().getAsLong(), 0, Library.LARGEST_PROGRAM + 1));
                }
            }
        } catch (IllegalStateException | UnsupportedOperationException | NumberFormatException e) {
            throw new Broken("files: a list of names");
        }
        return result;
    }

    /** With what GitHub says now, for the same files. */
    Remote with(int stars) { return new Remote(owner, repository, pushed, stars, program, version, licence, paths); }
}
