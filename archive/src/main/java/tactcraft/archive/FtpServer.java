package tactcraft.archive;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;

/**
 * The archive for a whole network, several callers at a time. Its directories: every program of this world, and GITHUB with
 * those of all worlds by their owners. Nobody can change anything here.
 */
public final class FtpServer {
    private static final int PORT = 21, DATA = 20, SECOND = 20, PATIENCE = 5 * 60 * SECOND, MOST = 12, LONGEST_LINE = 300;
    private static final String LIST = "LIST.TXT", GITHUB = "GITHUB";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM dd  yyyy", Locale.ENGLISH).withZone(ZoneOffset.UTC);

    private final IpHost host;
    private final Library library;
    private final Catalog catalog;
    private final List<Session> sessions = new ArrayList<>();

    /** @param catalog programs from GitHub, or null */
    public FtpServer(IpHost host, Library library, Catalog catalog) {
        this.host = host;
        this.library = library;
        this.catalog = catalog;
        host.listen(PORT, connection -> {
            if (sessions.size() >= MOST) {
                return null;
            }
            Session session = new Session(connection);
            sessions.add(session);
            return session;
        });
    }

    public int callers() { return sessions.size(); }

    /** After {@link IpHost#tick}. */
    public void tick() { List.copyOf(sessions).forEach(Session::tick); }

    // ---- What there is ----

    /** @param content null for a directory */
    private record Entry(int size, long changed, Function<Void, CompletableFuture<byte[]>> content) { }

    private Map<String, Entry> directory(List<String> path) {
        Map<String, Entry> result = new TreeMap<>();
        if (path.isEmpty()) {
            byte[] list = list();
            result.put(LIST, new Entry(list.length, 0, x -> CompletableFuture.completedFuture(list)));
            library.programs().forEach(p -> result.put(p.name(), new Entry(0, p.changed(), null)));
            if (catalog != null && library.get(GITHUB) == null) {
                result.put(GITHUB, new Entry(0, 0, null));
            }
            return result;
        }
        Program own = library.get(path.getFirst());
        if (own != null) {
            if (path.size() > 1) {
                return null;
            }
            own.files().forEach((name, size) -> result.put(name, new Entry(size, own.changed(), x -> {
                try {
                    return CompletableFuture.completedFuture(library.read(own, name));
                } catch (IOException e) {
                    return CompletableFuture.failedFuture(e);
                }
            })));
            return result;
        }
        if (catalog == null || !path.getFirst().equals(GITHUB) || path.size() > 3) {
            return null;
        }
        for (Remote remote : catalog.programs()) {
            String owner = remote.owner().toUpperCase(Locale.ROOT);
            if (path.size() == 1) {
                result.put(owner, new Entry(0, remote.program().changed(), null));
            } else if (owner.equals(path.get(1))) {
                String name = result.containsKey(remote.program().name()) || isTwice(remote) ? remote.repository().toUpperCase(Locale.ROOT) : remote.program().name();
                if (path.size() == 2) {
                    result.put(name, new Entry(0, remote.program().changed(), null));
                } else if (name.equals(path.get(2))) {
                    remote.program().files().forEach((file, size) -> result.put(file, new Entry(size, remote.program().changed(),
                            x -> catalog.fetch(remote).thenApply(f -> f.files().get(file)))));
                }
            }
        }
        return result.isEmpty() && path.size() > 1 ? null : result;
    }

    /** Whether its owner has another program with this name. */
    private boolean isTwice(Remote remote) {
        return catalog.programs().stream().filter(r -> r.owner().equalsIgnoreCase(remote.owner()) && r.program().name().equals(remote.program().name())).count() > 1;
    }

    /** All programs with what they are, for people. */
    private byte[] list() {
        StringBuilder text = new StringBuilder("ENDER ARCHIVE\r\n\r\nPrograms by players of this world: CD NAME, then MGET *.*\r\n\r\n");
        library.programs().forEach(p -> text.append(line(p, p.author())));
        if (catalog != null) {
            text.append("\r\nPrograms of all worlds, from GitHub: CD GITHUB/OWNER/NAME\r\n\r\n");
            catalog.programs().stream().sorted(Comparator.comparing((Remote r) -> r.owner().toUpperCase(Locale.ROOT)))
                    .forEach(r -> text.append(line(r.program(), r.owner())));
        }
        return text.toString().getBytes(StandardCharsets.US_ASCII);
    }

    private static String line(Program p, String owner) {
        String line = String.format("%-9s", p.name()) + owner + ": " + p.title() + " (" + p.needs() + ")";
        return line.substring(0, Math.min(line.length(), 79)) + "\r\n";
    }

    // ---- One caller ----

    private final class Session implements IpHost.Peer {
        private final IpHost.Connection control;
        private final StringBuilder line = new StringBuilder();
        private List<String> path = List.of();
        private boolean named, welcome, binary;
        private int silence;
        // The next file or list
        private int passive;
        private int[] active;
        private IpHost.Connection data;
        private boolean connected;
        private byte[] waiting;
        private CompletableFuture<byte[]> coming;

        Session(IpHost.Connection control) { this.control = control; }

        @Override
        public void connected() {
            if (catalog != null) {
                catalog.refresh();
            }
            say("220 Ender archive. Any name and password will do.");
        }

        private void say(String text) { control.send((text + "\r\n").getBytes(StandardCharsets.US_ASCII)); }

        @Override
        public void received(byte[] characters) {
            silence = 0;
            for (byte b : characters) {
                if (b == '\n') {
                    String entered = line.toString().strip();
                    line.setLength(0);
                    if (!entered.isEmpty()) {
                        command(entered);
                    }
                } else if (b != '\r' && line.length() < LONGEST_LINE) {
                    line.append((char) (b & 0x7F));
                }
            }
        }

        @Override
        public void finished() { control.close(); }

        @Override
        public void closed() {
            sessions.remove(this);
            coming = null;
            drop();
        }

        /** Forgets the way for the next file. */
        private void drop() {
            if (passive != 0) {
                host.stop(passive);
                passive = 0;
            }
            active = null;
            waiting = null;
            connected = false;
            IpHost.Connection old = data;
            data = null;
            if (old != null) {
                old.abort();
            }
        }

        private void tick() {
            if (coming != null && coming.isDone()) {
                CompletableFuture<byte[]> done = coming;
                coming = null;
                byte[] content = done.isCompletedExceptionally() ? null : done.join();
                if (content == null) {
                    say("550 It did not come. Perhaps there is no internet now.");
                    drop();
                } else {
                    give(content);
                }
            }
            if (coming != null || waiting != null || data != null) {
                silence = 0;
            } else if (++silence == PATIENCE) {
                say("421 Nobody there? Goodbye.");
                control.close();
            } else if (silence > PATIENCE + 10 * SECOND) {
                control.abort();
            }
        }

        private void command(String entered) {
            int space = entered.indexOf(' ');
            String word = (space < 0 ? entered : entered.substring(0, space)).toUpperCase(Locale.ROOT), rest = space < 0 ? "" : entered.substring(space + 1).strip();
            switch (word) {
                case "USER" -> {
                    named = true;
                    say("331 And a password.");
                }
                case "PASS" -> {
                    welcome = named;
                    say(named ? "230-Welcome. " + LIST + " says what there is.\r\n230 User logged in." : "503 First a name.");
                }
                case "QUIT" -> {
                    say("221 Goodbye.");
                    control.close();
                }
                case "NOOP" -> say("200 Yes.");
                case "SYST" -> say("215 UNIX Type: L8");
                default -> {
                    if (welcome) {
                        order(word, rest);
                    } else {
                        say("530 First a name and a password.");
                    }
                }
            }
        }

        private void order(String word, String rest) {
            switch (word) {
                case "TYPE" -> {
                    binary = !rest.toUpperCase(Locale.ROOT).startsWith("A");
                    say("200 Type is " + (binary ? "I." : "A."));
                }
                case "MODE", "STRU" -> say("200 Good.");
                case "PWD", "XPWD" -> say("257 \"/" + String.join("/", path) + "\" is where you are.");
                case "CWD", "XCWD" -> go(resolve(rest));
                case "CDUP", "XCUP" -> go(resolve(".."));
                case "PASV" -> passive();
                case "PORT" -> {
                    drop();
                    int[] parts = rest.matches("\\d{1,3}(,\\d{1,3}){5}") ? java.util.Arrays.stream(rest.split(",")).mapToInt(Integer::parseInt).toArray() : null;
                    // Only to the caller itself
                    if (parts == null || !java.util.stream.IntStream.range(0, 4).allMatch(i -> parts[i] == (control.remote[i] & 0xFF)) || parts[4] > 255 || parts[5] > 255) {
                        say("501 That is not your address.");
                    } else {
                        active = parts;
                        say("200 Good.");
                    }
                }
                case "LIST", "NLST" -> {
                    String where = rest.replaceFirst("^-\\S*\\s*", "");
                    show(where.contains("*") ? "" : where, word.equals("NLST"));
                }
                case "SIZE" -> {
                    Entry entry = find(rest);
                    say(entry == null || entry.content == null || entry.size == 0 ? "550 Nobody knows." : "213 " + entry.size);
                }
                case "RETR" -> {
                    Entry entry = find(rest);
                    if (entry == null || entry.content == null) {
                        say("550 There is no such file.");
                    } else if (isReady()) {
                        say("150 Here it comes.");
                        coming = entry.content.apply(null);
                    }
                }
                case "ABOR" -> {
                    coming = null;
                    drop();
                    say("226 Stopped.");
                }
                case "STOR", "APPE", "STOU", "DELE", "MKD", "XMKD", "RMD", "XRMD", "RNFR" -> say("550 Give programs at the serial port of the archive, with PUT.");
                default -> say("502 I do not know this word.");
            }
        }

        private List<String> resolve(String text) {
            List<String> result = new ArrayList<>(text.startsWith("/") || text.startsWith("\\") ? List.of() : path);
            for (String part : text.toUpperCase(Locale.ROOT).split("[/\\\\]")) {
                if (part.equals("..")) {
                    if (!result.isEmpty()) {
                        result.removeLast();
                    }
                } else if (!part.isEmpty() && !part.equals(".")) {
                    result.add(part);
                }
            }
            return result;
        }

        private void go(List<String> to) {
            if (directory(to) == null) {
                say("550 There is no such directory.");
            } else {
                path = List.copyOf(to);
                say("250 You are in /" + String.join("/", path));
            }
        }

        private Entry find(String text) {
            List<String> all = resolve(text);
            Map<String, Entry> directory = all.isEmpty() ? null : directory(all.subList(0, all.size() - 1));
            return directory == null ? null : directory.get(all.getLast());
        }

        private void show(String where, boolean names) {
            Map<String, Entry> entries = directory(resolve(where));
            if (entries == null) {
                say("550 There is no such directory.");
                return;
            }
            if (!isReady()) {
                return;
            }
            StringBuilder text = new StringBuilder();
            entries.forEach((name, e) -> text.append(names ? "" : String.format("%s 1 ftp ftp %8d %s ", e.content == null ? "drwxr-xr-x" : "-r--r--r--", e.size,
                    DATE.format(Instant.ofEpochMilli(e.changed)))).append(name).append("\r\n"));
            say("150 Here it comes.");
            give(text.toString().getBytes(StandardCharsets.US_ASCII));
        }

        // ---- Files ----

        private boolean isReady() {
            if (coming != null || waiting != null) {
                say("450 One thing after the other.");
                return false;
            }
            if (passive == 0 && active == null) {
                say("425 First PASV or PORT.");
                return false;
            }
            return true;
        }

        private void passive() {
            drop();
            int port;
            do {
                port = ThreadLocalRandom.current().nextInt(20_000, 60_000);
            } while (!host.isFree(port));
            passive = port;
            host.listen(port, connection -> {
                if (data != null || !java.util.Arrays.equals(connection.remote, control.remote)) {
                    return null;
                }
                data = connection;
                return new Data(connection);
            });
            byte[] a = control.local;
            say("227 Entering Passive Mode (" + (a[0] & 0xFF) + "," + (a[1] & 0xFF) + "," + (a[2] & 0xFF) + "," + (a[3] & 0xFF) + "," + port / 256 + "," + port % 256 + ")");
        }

        private void give(byte[] content) {
            waiting = content;
            if (active != null) {
                data = host.connect(control, DATA, active[4] * 256 + active[5], new Data(null));
            } else if (connected) {
                start();
            }
        }

        private void start() {
            data.send(waiting);
            data.close();
        }

        private final class Data implements IpHost.Peer {
            /** Null for one that we begin. */
            private IpHost.Connection mine;

            Data(IpHost.Connection mine) { this.mine = mine; }

            @Override
            public void connected() {
                connected = true;
                mine = mine == null ? data : mine;
                if (waiting != null) {
                    start();
                }
            }

            @Override
            public void delivered() {
                if (mine == data && waiting != null) {
                    say("226 That was all.");
                    waiting = null;
                    release();
                }
            }

            @Override
            public void closed() {
                if (mine == data && data != null) {
                    if (waiting != null && waiting.length == 0) {
                        say("226 That was all.");
                    } else if (waiting != null) {
                        say("426 The connection broke.");
                    }
                    waiting = null;
                    release();
                }
            }

            /** The connection says goodbye on its own. */
            private void release() {
                data = null;
                connected = false;
                active = null;
                if (passive != 0) {
                    host.stop(passive);
                    passive = 0;
                }
            }
        }
    }
}
