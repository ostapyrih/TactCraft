package tactcraft.archive;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;
import java.util.zip.CRC32;

/**
 * One command of REPO.COM. The program at the other end only does what it is asked: it shows a text, reads a line, lists the
 * files of its directory, reads and writes them. See repo.asm for the questions. Everything happens in {@link #tick} and
 * {@link #receive}, which the same thread calls.
 */
final class RepoSession {
    static final int MOST_FILES = Library.MOST_FILES;
    private static final int SECOND = 20, AGAIN = 6 * SECOND, SILENCE = 90 * SECOND, FOR_PEOPLE = 10 * 60 * SECOND, STILL_THERE = 10 * SECOND;
    private static final int HEADER = 18;
    /** What REPO keeps in the directory, and beside itself. */
    private static final String STATE = "REPO.DAT", SETTINGS = "*", FRESH = "REPO.$$$";

    /** @param crc CRC-32 of the content */
    private record Local(int size, int crc) { }

    /** What a file was at the last commit. */
    private record Known(int size, int crc, String sha, String path) { }

    /** Stops the command with a sentence. */
    private static Publisher.Problem no(String reason) { return new Publisher.Problem(reason); }

    private final Consumer<byte[]> line;
    private final int id, block, again;
    /** Where the archive is, for people. */
    private final String way;
    private final Library library;
    private final Shelf catalog;
    private final Publisher publisher;
    private final Deque<Question> questions = new ArrayDeque<>();
    private int number, waited, silent, idle;
    private boolean over;

    private record Question(char type, int number, byte[] data, CompletableFuture<byte[]> answer) { }

    /** What other threads work on. */
    private record Waiting<T>(CompletableFuture<T> there, CompletableFuture<T> here) {
        boolean pass() {
            if (!there.isDone()) {
                return false;
            }
            there.whenComplete((value, problem) -> {
                if (problem == null) {
                    here.complete(value);
                } else {
                    here.completeExceptionally(problem);
                }
            });
            return true;
        }
    }

    private Waiting<?> waiting;

    // The directory
    private String address, commit;
    /** Null in a repository made by hand, which has no folders for the source and for the program. */
    private String name, kind;
    private final Map<String, Known> known = new TreeMap<>();
    private Map<String, Local> local;
    private String player;

    /**
     * @param line where frames go
     * @param block bytes that a frame may carry
     * @param way how the command came
     * @param catalog null without GitHub
     */
    RepoSession(Consumer<byte[]> line, int id, int block, String command, String way, Library library, Shelf catalog, Publisher publisher) {
        this.line = line;
        this.id = id;
        this.block = block;
        again = block < 200 ? 2 * AGAIN : AGAIN;  // the radio
        this.way = way;
        this.library = library;
        this.catalog = catalog;
        this.publisher = publisher;
        run(command.strip()).whenComplete((done, problem) -> {
            if (over) {
                return;
            }
            String text = "";
            if (problem != null) {
                Throwable cause = problem instanceof CompletionException ? problem.getCause() : problem;
                text = cause instanceof Publisher.Problem ? cause.getMessage() : "It did not work. Perhaps there is no internet now.";
            }
            byte[] words = (text.isEmpty() ? "" : text + "\r\n").getBytes(StandardCharsets.ISO_8859_1);
            byte[] data = new byte[1 + Math.min(words.length, block - 1)];
            data[0] = (byte) (problem == null ? 0 : 1);
            System.arraycopy(words, 0, data, 1, data.length - 1);
            ask('Z', data).whenComplete((a, b) -> over = true);
        });
    }

    /** What people typed behind REPO, from the message that begins it. */
    static String command(Frames.Message begin) {
        return GitHub.plain(new String(begin.data(), StandardCharsets.ISO_8859_1), 120);
    }

    int id() { return id; }

    boolean isOver() { return over; }

    void stop() {
        if (!over) {
            end();
            send('X', 0, new byte[0]);
        }
    }

    // ---- Questions to the program ----

    private void send(char type, int number, byte[] data) { line.accept(Frames.write(new Frames.Message(type, id, number, data))); }

    private CompletableFuture<byte[]> ask(char type, byte[] data) {
        number = number % 0xFFFF + 1;
        Question question = new Question(type, number, data, new CompletableFuture<>());
        questions.add(question);
        if (questions.size() == 1) {
            send(type, question.number, data);
            waited = 0;
        }
        idle = 0;
        return question.answer;
    }

    /** Nobody waits for the player or GitHub any more. */
    private void end() {
        over = true;
        if (waiting != null) {
            waiting.there.cancel(true);
            waiting = null;
        }
    }

    void receive(Frames.Message message) {
        if (over || message.session() != id) {
            return;
        }
        silent = 0;
        if (message.type() == 'X') {
            end();
            return;
        }
        Question first = questions.peek();
        if (message.type() == 'A' && first != null && message.number() == first.number) {
            questions.remove();
            Question next = questions.peek();
            if (next != null) {
                send(next.type, next.number, next.data);
                waited = 0;
            }
            first.answer.complete(message.data());
        }
    }

    /** @param quiet whether everything it said is on its way */
    void tick(boolean quiet) {
        if (over) {
            return;
        }
        Question first = questions.peek();
        if (first != null) {
            if (++silent > (first.type == 'Q' ? FOR_PEOPLE : first.type == 'Z' ? 3 * again : SILENCE)) {
                stop();
            } else if (quiet && ++waited >= again) {
                send(first.type, first.number, first.data);
                waited = 0;
            }
        } else if (++idle >= STILL_THERE) {
            ask('N', new byte[0]);
        }
        Waiting<?> now = waiting;
        if (now != null && now.there.isDone()) {
            waiting = null;
            now.pass();
        }
    }

    /** Lets the command go on in our thread. */
    private <T> CompletableFuture<T> here(CompletableFuture<T> there) {
        Waiting<T> next = new Waiting<>(there, new CompletableFuture<>());
        waiting = next;
        return next.here;
    }

    private static CompletableFuture<Void> done() { return CompletableFuture.completedFuture(null); }

    private static byte[] ascii(String text) { return text.getBytes(StandardCharsets.ISO_8859_1); }

    private CompletableFuture<Void> say(String text) {
        byte[] all = ascii(text.replace("\n", "\r\n") + "\r\n");
        CompletableFuture<byte[]> last = null;
        for (int i = 0; i < all.length; i += block) {
            last = ask('T', Arrays.copyOfRange(all, i, Math.min(all.length, i + block)));
        }
        return last.thenApply(x -> null);
    }

    private CompletableFuture<String> question(String text) {
        return ask('Q', ascii(text)).thenApply(a -> GitHub.plain(new String(a, StandardCharsets.ISO_8859_1), 80).strip());
    }

    private CompletableFuture<String> question(String text, String missing, Function<String, Boolean> good, String wrong) {
        return question(text).thenCompose(a -> {
            String given = a.isEmpty() ? missing : a;
            if (given == null) {
                throw no("Never mind.");
            }
            return good.apply(given) ? CompletableFuture.completedFuture(given) : say(wrong).thenCompose(x -> question(text, missing, good, wrong));
        });
    }

    private static byte[] place(int offset, String name, int more) {
        byte[] data = new byte[HEADER + more];
        for (int i = 0; i < 4; i++) {
            data[i] = (byte) (offset >> 8 * i);
        }
        System.arraycopy(ascii(name), 0, data, 4, name.length());
        return data;
    }

    /** Null when there is no such file. */
    private CompletableFuture<byte[]> read(String name, int longest) { return read(name, longest, new ByteArrayOutputStream()); }

    private CompletableFuture<byte[]> read(String name, int longest, ByteArrayOutputStream have) {
        int most = block - 1;
        return ask('F', withLength(have.size(), name, most)).thenCompose(a -> {
            if (a.length == 0 || a[0] != 0) {
                return CompletableFuture.completedFuture(null);
            }
            have.write(a, 1, a.length - 1);
            if (have.size() > longest) {
                throw no(name + " is too big.");
            }
            return a.length - 1 < most ? CompletableFuture.completedFuture(have.toByteArray()) : read(name, longest, have);
        });
    }

    /** The name has 13 bytes with its zero; the number of bytes wanted follows. */
    private static byte[] withLength(int offset, String name, int length) {
        byte[] data = place(offset, name, 1);
        data[17] = (byte) length;
        data[18] = (byte) (length >> 8);
        return data;
    }

    /** Under another name first, so that a break leaves the old one. */
    private CompletableFuture<Void> write(String name, byte[] content) {
        return writeFrom(name.equals(SETTINGS) ? name : FRESH, content, 0).thenCompose(x -> name.equals(SETTINGS) ? done()
                : ask('M', place(0, name, 0)).thenApply(a -> good(a, name)));
    }

    private CompletableFuture<Void> writeFrom(String name, byte[] content, int from) {
        int size = Math.min(block - HEADER, content.length - from);
        byte[] data = place(from, name, size);
        System.arraycopy(content, from, data, HEADER, size);
        return ask('W', data).thenCompose(a -> {
            good(a, name);
            return from + size < content.length ? writeFrom(name, content, from + size) : done();
        });
    }

    private static Void good(byte[] answer, String name) {
        if (answer.length == 0 || answer[0] != 0) {
            throw no("Cannot write " + name + ". Is the disk full or protected?");
        }
        return null;
    }

    static boolean isOurs(String name) { return name.matches("V?REPO\\.(COM|DAT|CFG|\\$\\$\\$)"); }

    /** Fills {@link #local}. */
    private CompletableFuture<Void> list() {
        local = new TreeMap<>();
        return list(0);
    }

    private CompletableFuture<Void> list(int index) {
        return ask('L', new byte[] {(byte) index, (byte) (index >> 8)}).thenCompose(a -> {
            if (a.length < 21) {
                return done();
            }
            int end = 0;
            while (end < 12 && a[end] != 0) {
                end++;
            }
            String name = new String(a, 0, end, StandardCharsets.ISO_8859_1);
            if (Program.isFileName(name) && !isOurs(name)) {
                local.put(name, new Local(number(a, 13), number(a, 17)));
            }
            if (local.size() > MOST_FILES) {
                throw no("There are more than " + MOST_FILES + " files here. Keep a program in a directory of its own.");
            }
            return list(index + 1);
        });
    }

    private static int number(byte[] data, int at) { return Frames.word(data, at) | Frames.word(data, at + 2) << 16; }

    // ---- What it remembers ----

    private CompletableFuture<Void> load() {
        return read(STATE, 20_000).thenAccept(content -> {
            address = commit = name = kind = null;
            known.clear();
            if (content == null) {
                return;
            }
            for (String each : new String(content, StandardCharsets.ISO_8859_1).split("\r?\n")) {
                String[] words = each.split(" ");
                try {
                    if (words[0].equals("PROGRAM") && Program.isName(words[1]) && words[2].matches("game|program")) {
                        name = words[1];
                        kind = words[2];
                    } else if (words[0].equals("REPO") && GitHub.isAddress(words[1])) {
                        address = words[1];
                    } else if (words[0].equals("COMMIT") && words[1].matches("[0-9a-f]{40}")) {
                        commit = words[1];
                    } else if (words[0].equals("FILE") && Program.isFileName(words[1]) && words[4].matches("[0-9a-f]{40}") && GitHub.isPath(words[5])) {
                        known.put(words[1], new Known(Integer.parseInt(words[2]), Integer.parseUnsignedInt(words[3], 16), words[4], words[5]));
                    }
                } catch (ArrayIndexOutOfBoundsException | NumberFormatException e) {
                    // not ours
                }
            }
        });
    }

    private CompletableFuture<Void> loadExisting() {
        return load().thenRun(() -> {
            if (address == null) {
                throw no("This directory has no repository. Make one with REPO NEW, or take one with REPO GET.");
            }
        });
    }

    private CompletableFuture<Void> save() {
        // REPO.COM reads the first line, too: it builds the program before it sends it
        StringBuilder text = new StringBuilder((kind == null ? "" : "PROGRAM " + name + " " + kind + "\r\n") + "REPO " + address + "\r\n" + (commit == null ? "" : "COMMIT " + commit + "\r\n"));
        known.forEach((name, k) -> text.append(String.format("FILE %s %d %08x %s %s\r\n", name, k.size, k.crc, k.sha, k.path)));
        return write(STATE, ascii(text.toString()));
    }

    private CompletableFuture<Void> askPlayer(boolean again) {
        return read(SETTINGS, 1000).thenCompose(content -> {
            String text = content == null ? "" : new String(content, StandardCharsets.ISO_8859_1);
            String saved = text.startsWith("PLAYER ") ? text.substring(7).strip() : "";
            if (isPlayer(saved) && !again) {
                player = saved;
                return done();
            }
            return question("Your name in Minecraft" + (isPlayer(saved) ? " (Enter: " + saved + ")" : "") + ": ", isPlayer(saved) ? saved : null,
                    RepoSession::isPlayer, "That is no name of a player.").thenCompose(name -> {
                player = name;
                // A protected floppy forgets it, and that is all
                return write(SETTINGS, ascii("PLAYER " + name + "\r\n")).exceptionally(x -> null);
            });
        });
    }

    private static boolean isPlayer(String name) { return name.matches("[A-Za-z0-9_]{1,16}"); }

    private CompletableFuture<String> publish(Publisher.Task task) {
        return say("Look at the window of the game: it asks " + player + ".").thenCompose(x -> here(publisher.ask(player, task)));
    }

    private static int crc(byte[] content) {
        CRC32 crc = new CRC32();
        crc.update(content);
        return (int) crc.getValue();
    }

    /** The number that Git gives a file. */
    static String blob(byte[] content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            digest.update(ascii("blob " + content.length + "\0"));
            return HexFormat.of().formatHex(digest.digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- Commands ----

    private CompletableFuture<Void> run(String command) {
        String[] words = command.split("\\s+", 2);
        String argument = words.length > 1 ? words[1].strip() : "";
        try {
            if (catalog == null && !words[0].isEmpty() && !words[0].equalsIgnoreCase("LIST") && !words[0].equalsIgnoreCase("GAMES") && !(words[0].toUpperCase(Locale.ROOT).matches("GET|INSTALL|SOURCE") && argument.indexOf('/') < 0)) {
                throw no("This archive has no way to GitHub.");
            }
            return switch (words[0].toUpperCase(Locale.ROOT)) {
                case "LOGIN" -> where().thenCompose(x -> askPlayer(true)).thenCompose(x -> publish(new Publisher.Login())).thenCompose(name -> say("Hello, " + name + "!"));
                case "LOGOUT" -> askPlayer(false).thenCompose(x -> publish(new Publisher.Logout())).thenCompose(x -> say("The key is deleted."));
                case "NEW" -> create(argument.toUpperCase(Locale.ROOT));
                case "STATUS" -> loadExisting().thenCompose(x -> list()).thenCompose(x -> status());
                case "COMMIT" -> commit(argument.replace("\"", "").strip());
                case "PULL" -> loadExisting().thenCompose(x -> pull());
                case "GET" -> get(argument);
                case "INSTALL" -> install(find(argument, "INSTALL"));
                case "SOURCE" -> source(find(argument, "SOURCE"));
                case "LIST" -> programs(argument.equalsIgnoreCase("GAMES"), argument.equalsIgnoreCase("GAMES") ? "" : argument.toUpperCase(Locale.ROOT));
                case "GAMES" -> programs(true, argument.toUpperCase(Locale.ROOT));
                case "LOG" -> loadExisting().thenCompose(x -> here(catalog.history(address))).thenCompose(lines -> say(String.join("\n", lines)));
                default -> where().thenCompose(x -> say("""
                        Programs of all worlds, and yours among them.
                          REPO LIST [word]     programs in the archive
                          REPO GAMES           only cartridges for consoles
                          REPO INSTALL NAME    makes one ready to run
                          REPO SOURCE NAME     its source, to read and change
                        Your own:
                          REPO LOGIN           once, with your account of GitHub
                          REPO NEW NAME        a directory and a public repository
                          REPO BUILD           makes the program from its source
                          REPO STATUS          what has changed here
                          REPO COMMIT "text"   builds and sends all changes
                          REPO PULL            takes newer files
                          REPO LOG             the last commits
                          REPO LOGOUT"""));
            };
        } catch (Publisher.Problem e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    /** People should see that everything goes through the archive, and how. */
    private CompletableFuture<Void> where() { return say("Ender archive: " + way + "."); }

    /** A line for each: what GET wants, and what it is. */
    private CompletableFuture<Void> programs(boolean games, String word) {
        return catalog == null ? listed(games, word) : here(catalog.refreshed()).thenCompose(x -> listed(games, word));
    }

    private CompletableFuture<Void> listed(boolean games, String word) {
        TreeMap<String, String> lines = new TreeMap<>();
        library.programs().stream().filter(p -> p.matches(word) && (!games || p.isGame())).forEach(p -> lines.put(p.name(), p.title()));
        if (catalog != null) {
            catalog.programs().stream().filter(r -> (r.program().matches(word) || r.address().toUpperCase(Locale.ROOT).contains(word)) && (!games || r.program().isGame()))
                    .forEach(r -> lines.put(r.address(), r.program().title()));
        }
        if (lines.isEmpty()) {
            throw no("There are no such programs.");
        }
        StringBuilder text = new StringBuilder();
        lines.forEach((name, title) -> {
            String line = String.format("%-25s ", name) + title;
            text.append(line, 0, Math.min(line.length(), 76)).append('\n');
        });
        return say(text.toString().stripTrailing());
    }

    /** What a directory is for, see enter_folder in repo.asm. */
    private static final int FOR_GAMES = 1, FOR_A_PROGRAM = 2, FOR_SOURCE = 3;

    /** Goes to a directory, a new one if necessary. The program knows where it is; the answer is its path. */
    private CompletableFuture<String> enter(int purpose, String name) {
        byte[] data = new byte[1 + name.length() + 1];
        data[0] = (byte) purpose;
        System.arraycopy(ascii(name), 0, data, 1, name.length());
        return ask('D', data).thenApply(a -> {
            if (a.length == 0) {
                throw no("Your REPO is too old for this. Take it from a new floppy.");
            }
            if (a[0] != 0) {
                throw no("Cannot make a directory for " + name + ". Is the disk full or protected?");
            }
            return GitHub.plain(new String(a, 1, a.length - 1, StandardCharsets.ISO_8859_1), 80);
        });
    }

    private CompletableFuture<Void> create(String argument) {
        String[] words = argument.split("\\s+"), texts = new String[3];
        String wanted = words[0];
        if (!Program.isName(wanted) || !wanted.matches("[A-Z0-9_][A-Z0-9_-]*") || words.length > 1 && !words[1].matches("GAME|PROGRAM")) {
            throw no("A name with up to 8 letters, as in REPO NEW SNAKE");
        }
        return enter(FOR_SOURCE, wanted).thenCompose(x -> load()).thenCompose(x -> {
            if (address != null) {
                throw no("This directory belongs to " + address + " already.");
            }
            return askPlayer(false);
        }).thenCompose(x -> list()).thenCompose(x -> {
            if (words.length > 1) {
                return CompletableFuture.completedFuture(words[1]);
            }
            String usual = local.keySet().stream().anyMatch(f -> Program.isCartridge(f) || f.endsWith(".TIL")) ? "G" : null;
            return question("A game for a console or a program for computers (G/P)" + (usual == null ? "" : ", Enter: G") + "? ", usual,
                    t -> t.toUpperCase(Locale.ROOT).matches("[GP].*"), "G or P, please.");
        }).thenCompose(which -> {
            texts[2] = which.toUpperCase(Locale.ROOT).startsWith("G") ? Remote.GAME : Remote.PROGRAM;
            return question("One line about it, in English: ", null, t -> Program.isText(t, Program.TITLE_LENGTH), "Up to " + Program.TITLE_LENGTH + " letters.");
        }).thenCompose(title -> {
            texts[0] = title;
            return texts[2].equals(Remote.GAME) ? CompletableFuture.completedFuture("a console")
                    : question("What does it need (Enter: XT)? ", "XT", t -> Program.isText(t, Program.NEEDS_LENGTH), "Up to " + Program.NEEDS_LENGTH + " letters.");
        }).thenCompose(needs -> publish(new Publisher.Create(wanted.toLowerCase(Locale.ROOT), wanted, texts[0], needs, texts[2]))).thenCompose(made -> {
            String[] parts = made.split(" ");
            if (parts.length != 2 || !GitHub.isAddress(parts[0]) || !parts[1].matches("[0-9a-f]{40}")) {
                throw no("GitHub answers strangely.");
            }
            address = parts[0];
            commit = parts[1];
            name = wanted;
            kind = texts[2];
            return save();
        }).thenCompose(x -> say("github.com/" + address + " is ready.")).thenCompose(x -> {
            if (local.keySet().stream().anyMatch(f -> f.equals("BUILD.BAT") || f.startsWith(name + "."))) {
                return say("Send your files: REPO COMMIT \"First version\"");
            }
            return write(name + ".BAS", beginning(kind)).thenCompose(y -> say("Here is something to begin with: EDIT " + name + ".BAS\n"
                    + (kind.equals(Remote.GAME) ? "GAME shows it and plays it. " : "REPO BUILD makes " + name + ".COM from it. ") + "Then send it: REPO COMMIT \"First version\""));
        });
    }

    /** A small program that works. */
    private static byte[] beginning(String kind) {
        try (var file = RepoSession.class.getResourceAsStream(kind + ".bas")) {
            return ascii(new String(file.readAllBytes(), StandardCharsets.ISO_8859_1).replace("\r", "").replace("\n", "\r\n"));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private List<String> changed() {
        return local.entrySet().stream().filter(f -> {
            Known k = known.get(f.getKey());
            return k == null || k.size != f.getValue().size || k.crc != f.getValue().crc;
        }).map(Map.Entry::getKey).toList();
    }

    private List<String> missing() { return known.keySet().stream().filter(f -> !local.containsKey(f)).toList(); }

    private String changes() {
        StringBuilder text = new StringBuilder();
        changed().forEach(f -> text.append(known.containsKey(f) ? "  changed  " : "  new      ").append(f).append('\n'));
        missing().forEach(f -> text.append("  deleted  ").append(f).append('\n'));
        return text.toString().stripTrailing();
    }

    private CompletableFuture<Void> status() {
        String changes = changes();
        return say("github.com/" + address + "\n" + (changes.isEmpty() ? "Nothing has changed here." : changes));
    }

    private CompletableFuture<Void> commit(String message) {
        if (!Program.isText(message, 100)) {
            throw no("Say what is new, as in REPO COMMIT \"Faster snakes\"");
        }
        Map<String, byte[]> contents = new TreeMap<>();
        return loadExisting().thenCompose(x -> list()).thenCompose(x -> {
            if (commit == null) {
                throw no("First: REPO PULL");
            }
            if (changed().isEmpty() && missing().isEmpty()) {
                throw no("Nothing has changed here.");
            }
            if (local.isEmpty()) {
                throw no("There are no files here any more.");
            }
            if (kind != null && local.keySet().stream().noneMatch(f -> kind.equals(Remote.GAME) ? Program.isCartridge(f) : !Program.isSource(f, false))) {
                throw no("There is only source here, and nothing that people can run. REPO BUILD makes it.");
            }
            if (local.values().stream().mapToLong(f -> f.size & 0xFFFFFFFFL).sum() > Library.LARGEST_PROGRAM) {
                throw no("Together the files are bigger than a floppy of 1.44 MB.");
            }
            return askPlayer(false);
        }).thenCompose(x -> say(changes())).thenCompose(x -> collect(changed().iterator(), contents)).thenCompose(x -> {
            Map<String, byte[]> files = new TreeMap<>();
            contents.forEach((name, content) -> files.put(path(name), content));
            return publish(new Publisher.Commit(address, commit, message, files, missing().stream().map(this::path).toList()));
        }).thenCompose(made -> {
            if (!made.matches("[0-9a-f]{40}")) {
                throw no("GitHub answers strangely.");
            }
            Map<String, String> paths = new TreeMap<>();
            contents.keySet().forEach(name -> paths.put(name, path(name)));
            missing().forEach(known::remove);
            contents.forEach((name, content) -> known.put(name, new Known(content.length, crc(content), blob(content), paths.get(name))));
            commit = made;
            return save();
        }).thenCompose(x -> say("Done. Archives show the new version within half an hour."));
    }

    /** Where a file belongs: where it was, in the folder for its kind, or beside the others. */
    private String path(String name) {
        Known k = known.get(name);
        if (k != null) {
            return k.path;
        }
        if (kind != null) {
            return (Program.isSource(name, kind.equals(Remote.GAME)) ? Remote.SOURCE : Remote.READY) + "/" + name;
        }
        String other = known.isEmpty() ? "" : known.values().iterator().next().path;
        return other.substring(0, other.lastIndexOf('/') + 1) + name;
    }

    private CompletableFuture<Void> collect(Iterator<String> names, Map<String, byte[]> to) {
        if (!names.hasNext()) {
            return done();
        }
        String name = names.next();
        return read(name, Library.LARGEST_PROGRAM).thenCompose(content -> {
            if (content == null) {
                throw no("Cannot read " + name + ".");
            }
            to.put(name, content);
            return collect(names, to);
        });
    }

    /**
     * What somebody has asked for.
     *
     * @param program of this world, or null
     * @param remote from the list of GitHub, or null
     * @param address for GitHub, or null
     */
    private record Found(Program program, Remote remote, String address) {
        String name() { return program != null ? program.name() : remote != null ? remote.program().name() : null; }
    }

    private Found find(String from, String command) {
        if (from.indexOf('/') < 0) {
            String name = from.toUpperCase(Locale.ROOT);
            Program program = library.get(name);
            if (program != null) {
                return new Found(program, null, null);
            }
            List<Remote> all = catalog == null ? List.of() : catalog.programs().stream().filter(r -> r.program().name().equals(name)).toList();
            if (all.size() != 1) {
                throw no(all.isEmpty() ? "There is no such program. REPO LIST shows all." : "There are several: "
                        + String.join(", ", all.stream().limit(5).map(Remote::address).toList()));
            }
            return new Found(null, all.getFirst(), all.getFirst().address());
        }
        if (!GitHub.isAddress(from)) {
            throw no("As in REPO " + command + " IVAN/SNAKE. REPO LIST shows all programs.");
        }
        // The list shows names in capitals, and so does DOS: people may mean the program
        Remote listed = catalog.programs().stream().filter(r -> r.owner().equalsIgnoreCase(from.substring(0, from.indexOf('/')))
                && (r.program().name().equalsIgnoreCase(from.substring(from.indexOf('/') + 1)) || r.address().equalsIgnoreCase(from))).findFirst().orElse(null);
        return new Found(null, listed, listed == null ? from : listed.address());
    }

    /** Makes a program ready to run, without its source. */
    private CompletableFuture<Void> install(Found from) {
        if (from.program != null) {
            return install(from.program.name(), from.program.title(), from.program.needs(), read(from.program));
        }
        if (from.remote != null) {
            Program program = from.remote.program();
            return say("Asking GitHub for " + from.address + "...").thenCompose(x -> here(catalog.fetch(from.remote)))
                    .thenCompose(kept -> install(program.name(), program.title(), program.needs(), kept.files()));
        }
        // Too new for the list
        return here(catalog.snapshot(from.address)).thenCompose(now -> {
            Map<String, byte[]> files = new TreeMap<>();
            if (now.name() == null) {
                throw no("It is not in the list yet. REPO GET takes all its files.");
            }
            return content(now, now.files().entrySet().stream().filter(f -> f.getValue().path().startsWith(now.folder())).iterator(), files)
                    .thenCompose(x -> install(now.name(), now.address(), null, files));
        });
    }

    private CompletableFuture<Void> content(Catalog.Snapshot from, Iterator<Map.Entry<String, Catalog.Source>> names, Map<String, byte[]> to) {
        if (!names.hasNext()) {
            return done();
        }
        var next = names.next();
        return here(catalog.content(from, next.getValue())).thenCompose(content -> {
            to.put(next.getKey(), content);
            return content(from, names, to);
        });
    }

    private CompletableFuture<Void> install(String program, String title, String needs, Map<String, byte[]> files) {
        boolean game = files.keySet().stream().anyMatch(Program::isCartridge);
        Map<String, byte[]> ready = new TreeMap<>(files);
        // All games are in one directory, where each can only have files with its own name
        ready.keySet().removeIf(f -> Program.isSource(f, game) || game && !Program.isCartridge(f) && !f.startsWith(program + "."));
        if (ready.isEmpty()) {
            throw no("There is only source, and nothing to install. REPO SOURCE " + program + " takes it.");
        }
        String[] place = new String[1];
        return say(program + ": " + title + (needs == null ? "" : "\nNeeds " + needs)).thenCompose(x -> enter(game ? FOR_GAMES : FOR_A_PROGRAM, program)).thenCompose(where -> {
            place[0] = where;
            return put(ready.entrySet().iterator(), game);
        }).thenCompose(x -> {
            if (game) {
                String file = ready.keySet().stream().filter(Program::isCartridge).findFirst().orElseThrow();
                return say("It is in " + place[0] + ". There "
                        + (file.endsWith(".NES") ? "TRY " + file + " plays it on a developer cartridge, and " : "") + "BURN " + file + " writes a chip.");
            }
            return start(program, place[0], ready);
        });
    }

    /** What people type to start it, or null when that is not clear. */
    static String main(String program, Set<String> files) {
        for (String ending : List.of(".COM", ".EXE", ".BAT")) {
            if (files.contains(program + ending)) {
                return program + ending;
            }
        }
        List<String> all = files.stream().filter(f -> f.matches("(?!INSTALL\\.|SETUP\\.).*\\.(COM|EXE)")).toList();
        return all.size() == 1 ? all.getFirst() : null;
    }

    private CompletableFuture<Void> start(String program, String place, Map<String, byte[]> files) {
        String main = main(program, files.keySet());
        CompletableFuture<Void> said;
        if (main == null) {
            said = say("It is in " + place + ".");
        } else {
            byte[] data = new byte[9 + 13];
            System.arraycopy(ascii(program), 0, data, 0, program.length());
            System.arraycopy(ascii(main), 0, data, 9, main.length());
            said = ask('I', data).thenCompose(a -> say("It is in " + place + ". " + (a.length > 0 && a[0] == 0 ? "Type " + program + " to start it from anywhere."
                    : "To start it: CD " + place + " and " + main.substring(0, main.indexOf('.'))) + (a.length > 1 && a[1] == 0 ? "\nVikna has an icon for it, too." : "")));
        }
        return !files.containsKey("INSTALL.BAT") ? said : said.thenCompose(x -> question("It has an INSTALL.BAT of its own. Run it now (Y/N)? "))
                .thenCompose(yes -> yes.toUpperCase(Locale.ROOT).startsWith("Y") ? ask('E', new byte[0]).thenApply(x -> null) : done());
    }

    /** @param careful whether files that are there already may be something else */
    private CompletableFuture<Void> put(Iterator<Map.Entry<String, byte[]>> files, boolean careful) {
        if (!files.hasNext()) {
            return done();
        }
        var next = files.next();
        CompletableFuture<byte[]> before = careful ? read(next.getKey(), Library.LARGEST_PROGRAM) : CompletableFuture.completedFuture(null);
        return before.thenCompose(old -> old == null || Arrays.equals(old, next.getValue()) ? CompletableFuture.completedFuture("Y")
                : question(next.getKey() + " is here already. Replace it (Y/N)? ")).thenCompose(yes -> yes.toUpperCase(Locale.ROOT).startsWith("Y")
                ? say(String.format("  %-12s %,9d bytes", next.getKey(), next.getValue().length)).thenCompose(x -> write(next.getKey(), next.getValue()))
                : done()).thenCompose(x -> put(files, careful));
    }

    /** Takes everything into a directory of its own, where people can change it. */
    private CompletableFuture<Void> source(Found from) {
        if (from.program != null) {
            boolean game = from.program.isGame();
            if (from.program.files().keySet().stream().noneMatch(f -> Program.isSource(f, game))) {
                throw no("Its author has not put the source there.");
            }
            return enter(FOR_SOURCE, from.program.name()).thenCompose(x -> copy(from.program)).thenCompose(x -> say(next(from.program.name(), from.program.files().keySet(), game)));
        }
        return say("Asking GitHub for " + from.address + "...").thenCompose(x -> here(catalog.snapshot(from.address))).thenCompose(now -> {
            boolean game = now.files().keySet().stream().anyMatch(Program::isCartridge);
            if (now.files().keySet().stream().noneMatch(f -> Program.isSource(f, game))) {
                throw no("Its author has not put the source there.");
            }
            String repository = now.address().substring(now.address().indexOf('/') + 1).toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9_-]", "");
            String program = now.name() != null ? now.name() : from.name() != null ? from.name() : repository.substring(0, Math.min(8, repository.length()));
            return enter(FOR_SOURCE, program).thenCompose(x -> load()).thenCompose(x -> {
                if (address != null && !address.equalsIgnoreCase(now.address())) {
                    throw no("The directory " + program + " belongs to " + address + " already.");
                }
                address = now.address();
                return pull(now);
            }).thenCompose(x -> say(next(program, now.files().keySet(), game)));
        });
    }

    private static String next(String program, Set<String> files, boolean game) {
        String file = Stream.of(".BAS", ".ASM").map(e -> program + e).filter(files::contains).findFirst().orElse(null);
        return "You are in its directory now. " + (game ? "GAME opens it. " : file != null ? "EDIT " + file + " shows it, REPO BUILD builds it. " : "");
    }

    /** All files, into this directory. */
    private CompletableFuture<Void> get(String wanted) {
        Found from = find(wanted, "GET");
        if (from.program != null) {
            return copy(from.program);
        }
        Remote listed = from.remote;
        return load().thenCompose(x -> {
            if (address != null) {
                throw no("This directory belongs to " + address + " already.");
            }
            address = from.address;
            // The archive keeps it then, for a time without internet
            return listed == null ? pull() : say("Asking GitHub for " + address + "...").thenCompose(y -> here(catalog.fetch(listed).exceptionally(e -> null)))
                    .thenCompose(kept -> {
                        CompletableFuture<Void> done = new CompletableFuture<>();
                        pull().whenComplete((y, problem) -> {
                            Throwable cause = problem instanceof CompletionException ? problem.getCause() : problem;
                            if (problem == null) {
                                done.complete(null);
                            } else if (kept == null || commit != null || !known.isEmpty() || cause instanceof Publisher.Problem p && p.getMessage().contains("not show")) {
                                done.completeExceptionally(cause);
                            } else {
                                say("GitHub does not answer, this is the copy that the archive has kept.").thenCompose(z -> copy(kept.files()))
                                        .whenComplete((z, worse) -> {
                                            if (worse == null) {
                                                done.complete(null);
                                            } else {
                                                done.completeExceptionally(worse);
                                            }
                                        });
                            }
                        });
                        return done;
                    });
        });
    }

    /** A program of this world. */
    private CompletableFuture<Void> copy(Program program) { return copy(read(program)); }

    private Map<String, byte[]> read(Program program) {
        Map<String, byte[]> files = new TreeMap<>();
        try {
            for (String file : program.files().keySet()) {
                files.put(file, library.read(program, file));
            }
        } catch (IOException e) {
            throw no("The archive cannot read it.");
        }
        return files;
    }

    private CompletableFuture<Void> copy(Map<String, byte[]> files) {
        return list().thenCompose(x -> copy(files.entrySet().iterator())).thenCompose(x -> say("The files are here."));
    }

    private CompletableFuture<Void> copy(Iterator<Map.Entry<String, byte[]>> files) {
        if (!files.hasNext()) {
            return done();
        }
        var next = files.next();
        Local mine = local.get(next.getKey());
        CompletableFuture<String> answer = mine == null || mine.size == next.getValue().length && mine.crc == crc(next.getValue())
                ? CompletableFuture.completedFuture("Y") : question(next.getKey() + " is here already. Replace it (Y/N)? ");
        return answer.thenCompose(yes -> yes.toUpperCase(Locale.ROOT).startsWith("Y")
                ? write(next.getKey(), next.getValue()).thenCompose(x -> say("  " + next.getKey())) : done()).thenCompose(x -> copy(files));
    }

    private CompletableFuture<Void> pull() {
        return here(catalog.snapshot(address)).thenCompose(this::pull);
    }

    private CompletableFuture<Void> pull(Catalog.Snapshot now) {
        if (now.commit().equals(commit)) {
            return say("You have the newest version.");
        }
        return list().thenCompose(x -> take(now, now.files().entrySet().iterator())).thenCompose(x -> {
                List<String> gone = known.keySet().stream().filter(f -> !now.files().containsKey(f)).toList();
                known.keySet().removeAll(gone);
                address = now.address();
                commit = now.commit();
                name = now.name();
                kind = now.kind();
                String text = gone.isEmpty() ? "" : "Not on GitHub any more, so delete here, or COMMIT brings it back: " + String.join(" ", gone) + "\n";
                return save().thenCompose(y -> say(text + "This is the newest version of " + address + " now."));
        });
    }

    private CompletableFuture<Void> take(Catalog.Snapshot from, Iterator<Map.Entry<String, Catalog.Source>> files) {
        if (!files.hasNext()) {
            return done();
        }
        var next = files.next();
        String name = next.getKey();
        Catalog.Source source = next.getValue();
        Known before = known.get(name);
        Local mine = local.get(name);
        boolean touched = mine != null && (before == null || before.size != mine.size || before.crc != mine.crc);
        if (before != null && before.sha.equals(source.sha())) {
            return take(from, files);
        }
        return here(catalog.content(from, source)).thenCompose(content -> {
            Known fresh = new Known(content.length, crc(content), source.sha(), source.path());
            CompletableFuture<String> answer = !touched || mine.size == fresh.size && mine.crc == fresh.crc ? CompletableFuture.completedFuture("Y")
                    : question(name + " was changed here, too. Take the one from GitHub and lose yours (Y/N)? ");
            return answer.thenCompose(yes -> {
                known.put(name, fresh);
                if (!yes.toUpperCase(Locale.ROOT).startsWith("Y")) {
                    return say("  " + name + " stays yours.");
                }
                return write(name, content).thenCompose(x -> say("  " + name));
            });
        }).thenCompose(x -> take(from, files));
    }
}
