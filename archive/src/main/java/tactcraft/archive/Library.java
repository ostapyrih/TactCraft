package tactcraft.archive;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * The programs of one world: a directory for each, with its files and tactcraft.json. Players change their programs with
 * a password; whoever runs the server may simply delete a directory.
 */
public final class Library {
    /** What a program may weigh: a floppy of the largest kind. */
    public static final int LARGEST_PROGRAM = 1_474_560;
    public static final int MOST_FILES = 32;
    private static final String MANIFEST = "tactcraft.json", PASSWORDS = "passwords.json", OLD = ".old";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** Why something was not done, in words for the caller. */
    public static final class Refusal extends Exception {
        Refusal(String reason) { super(reason); }
    }

    private final Path root;
    private final long most;
    private final Map<String, Program> programs = new TreeMap<>();
    /** Salt and hash, with a colon between them. */
    private final Map<String, String> passwords = new TreeMap<>();

    /** @param most bytes that all programs together may take */
    public Library(Path root, long most) throws IOException {
        this.root = Files.createDirectories(root);
        this.most = most;
        Path saved = root.resolve(PASSWORDS);
        if (Files.exists(saved)) {
            try {
                Passwords read = GSON.fromJson(Files.readString(saved), Passwords.class);
                if (read != null && read.passwords != null) {
                    passwords.putAll(read.passwords);
                }
            } catch (JsonParseException e) {
                throw new IOException("cannot read " + saved, e);
            }
        }
        restore();
        try (Stream<Path> directories = Files.list(root)) {
            for (Path directory : (Iterable<Path>) directories.filter(d -> Files.isRegularFile(d.resolve(MANIFEST)))::iterator) {
                Program program = load(directory);
                if (program != null) {
                    programs.put(program.name(), program);
                }
            }
        }
    }

    /** Takes back versions that were being replaced when the server stopped. */
    private void restore() throws IOException {
        List<Path> before;
        try (Stream<Path> directories = Files.list(root)) {
            before = directories.filter(d -> d.getFileName().toString().endsWith(OLD) && Files.isDirectory(d)).toList();
        }
        for (Path directory : before) {
            String file = directory.getFileName().toString();
            Path target = root.resolve(file.substring(0, file.length() - OLD.length()));
            if (!Files.exists(target)) {
                Files.move(directory, target);
            }
        }
    }

    private static final class Passwords {
        Map<String, String> passwords;
    }

    /** Null when somebody has broken it. */
    private static Program load(Path directory) throws IOException {
        try {
            Program program = GSON.fromJson(Files.readString(directory.resolve(MANIFEST)), Program.class);
            if (program == null || !program.name().equals(directory.getFileName().toString())) {
                return null;
            }
            for (var file : program.files().entrySet()) {
                Path path = directory.resolve(file.getKey());
                if (!Files.isRegularFile(path) || Files.size(path) != file.getValue()) {
                    return null;
                }
            }
            return program;
        } catch (RuntimeException e) {
            return null;
        }
    }

    public Collection<Program> programs() { return programs.values(); }

    public Program get(String name) { return programs.get(name); }

    public List<Program> newest() {
        List<Program> result = new ArrayList<>(programs.values());
        result.sort(Comparator.comparingLong(Program::changed).reversed());
        return result;
    }

    public List<Program> find(String text) { return programs.values().stream().filter(p -> p.matches(text)).toList(); }

    public byte[] read(Program program, String file) throws IOException {
        if (!program.files().containsKey(file)) {
            throw new IOException("no file " + file);
        }
        return Files.readAllBytes(root.resolve(program.name()).resolve(file));
    }

    /** Whether this is the password of a program that exists. */
    public boolean isOwner(String name, String password) {
        String saved = passwords.get(name);
        return saved != null && MessageDigest.isEqual(saved.getBytes(StandardCharsets.US_ASCII),
                hash(saved.substring(0, saved.indexOf(':')), password).getBytes(StandardCharsets.US_ASCII));
    }

    /**
     * Stores a program or a new version of one. The caller has checked the password of an old one.
     *
     * @param password for the first version, otherwise null
     */
    public Program publish(String name, String title, String author, String needs, long now, Map<String, byte[]> files, String password)
            throws IOException, Refusal {
        Program old = programs.get(name);
        long size = files.values().stream().mapToLong(f -> f.length).sum();
        if (files.size() > MOST_FILES || size > LARGEST_PROGRAM) {
            throw new Refusal("The program is too big.");
        }
        if (programs.values().stream().filter(p -> p != old).mapToLong(Program::size).sum() + size > most) {
            throw new Refusal("The archive is full.");
        }
        Map<String, Integer> sizes = new TreeMap<>();
        files.forEach((file, content) -> sizes.put(file, content.length));
        Program program = new Program(name, title, author, needs, old == null ? 1 : old.version() + 1, now, sizes);
        // Everything is written beside the old version, which goes only when the new one is complete.
        Path target = root.resolve(name), fresh = root.resolve(name + ".new");
        delete(fresh);
        Files.createDirectories(fresh);
        for (var file : files.entrySet()) {
            Files.write(fresh.resolve(file.getKey()), file.getValue());
        }
        Files.writeString(fresh.resolve(MANIFEST), GSON.toJson(program));
        Path before = root.resolve(name + OLD);
        delete(before);
        if (old != null) {
            Files.move(target, before);
        } else {
            delete(target);
        }
        Files.move(fresh, target);
        delete(before);
        if (old == null && password != null) {
            byte[] salt = new byte[8];
            new SecureRandom().nextBytes(salt);
            passwords.put(name, hash(HexFormat.of().formatHex(salt), password));
            savePasswords();
        }
        programs.put(name, program);
        return program;
    }

    public void remove(String name) throws IOException {
        if (programs.remove(name) != null) {
            delete(root.resolve(name));
            passwords.remove(name);
            savePasswords();
        }
    }

    private void savePasswords() throws IOException {
        Passwords saved = new Passwords();
        saved.passwords = passwords;
        Path fresh = root.resolve(PASSWORDS + ".new");
        Files.writeString(fresh, GSON.toJson(saved));
        Files.move(fresh, root.resolve(PASSWORDS), StandardCopyOption.REPLACE_EXISTING);
    }

    private static String hash(String salt, String password) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest((salt + password).getBytes(StandardCharsets.UTF_8));
            return salt + ":" + HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A directory of ours: it has no other directories in it. */
    private static void delete(Path directory) throws IOException {
        if (Files.isDirectory(directory)) {
            try (Stream<Path> files = Files.list(directory)) {
                for (Path file : (Iterable<Path>) files::iterator) {
                    Files.delete(file);
                }
            }
            Files.delete(directory);
        }
    }
}
