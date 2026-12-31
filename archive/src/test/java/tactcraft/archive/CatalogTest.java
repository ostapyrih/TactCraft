package tactcraft.archive;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CatalogTest {
    private static final String RAW = "https://raw.githubusercontent.com/";
    @TempDir Path directory;
    private Catalog catalog;
    private volatile long now = 1_000_000_000_000L;
    private volatile boolean offline;
    private volatile Web.Reply refusal;
    private final Map<String, byte[]> pages = new TreeMap<>();
    private final List<String> asked = java.util.Collections.synchronizedList(new ArrayList<>());
    private final Map<String, String[]> repositories = new TreeMap<>();

    private final Web web = (address, longest) -> {
        asked.add(address.toString());
        if (offline) {
            throw new IOException("no internet");
        }
        if (address.getHost().equals("api.github.com")) {
            if (refusal != null) {
                return refusal;
            }
            StringBuilder items = new StringBuilder();
            repositories.forEach((name, r) -> items.append(items.isEmpty() ? "" : ",").append("{\"full_name\":\"").append(name)
                    .append("\",\"pushed_at\":\"").append(r[0]).append("\",\"stargazers_count\":").append(r[1]).append("}"));
            return new Web.Reply(200, Map.of(), ("{\"total_count\":1,\"items\":[" + items + "]}").getBytes(StandardCharsets.UTF_8));
        }
        byte[] page = pages.get(address.toString());
        if (page != null && page.length > longest) {
            throw new IOException("too long");
        }
        return new Web.Reply(page == null ? 404 : 200, Map.of(), page == null ? new byte[0] : page);
    };

    private void open(List<String> only, List<String> hidden, long most, long shelf) {
        close();
        catalog = new Catalog(directory, web, () -> now, new Catalog.Settings("tactcraft-software", only, hidden, most, shelf));
    }

    @AfterEach
    void close() {
        if (catalog != null) {
            catalog.close();
        }
    }

    private void repository(String address, String pushed, int stars, String manifest, String... files) {
        repositories.put(address, new String[] {pushed, String.valueOf(stars)});
        pages.put(RAW + address + "/HEAD/tactcraft.json", manifest.getBytes(StandardCharsets.UTF_8));
        for (int i = 0; i < files.length; i += 2) {
            pages.put(RAW + address + "/HEAD/" + files[i], files[i + 1].getBytes(StandardCharsets.UTF_8));
        }
    }

    /** Everything that has been asked for is done when a task after it is done. */
    private void settle() throws Exception {
        Remote nobody = Remote.read("a", "b", "x", 0, 0, "{\"name\":\"X\",\"title\":\"x\",\"files\":[\"X\"]}");
        boolean before = offline;
        assertThrows(ExecutionException.class, () -> catalog.shelf("one").fetch(nobody).get(10, TimeUnit.SECONDS));
        offline = before;
    }

    private void search() throws Exception {
        now += 20 * 60_000;
        catalog.refresh();
        settle();
    }

    private String names() { return String.join(" ", catalog.programs().stream().map(Remote::address).toList()); }

    private void snake() {
        repository("Ivan/Snake.Game", "2026-05-01T10:00:00Z", 3,
                "{\"name\":\"snake\",\"title\":\"Eats apples\",\"version\":\"1.2\",\"license\":\"MIT\",\"needs\":\"XT, CGA\",\"folder\":\"build/dos\",\"files\":[\"snake.com\",\"README.TXT\"]}",
                "build/dos/snake.com", "code", "build/dos/README.TXT", "text");
    }

    @Test
    void findsByTopicAndKeepsWhatItHasFetched() throws Exception {
        snake();
        open(List.of(), List.of(), 5_000_000, 5_000_000);
        search();
        Remote snake = catalog.programs().getFirst();
        assertEquals("SNAKE by Ivan 1.2 MIT 3", snake.program().name() + " by " + snake.program().author() + " " + snake.version() + " " + snake.licence() + " " + snake.stars());
        assertTrue(asked.getFirst().contains("q=topic:tactcraft-software&"), asked.getFirst());
        Catalog.Fetched files = catalog.shelf("one").fetch(snake).get(10, TimeUnit.SECONDS);
        assertEquals("code", new String(files.files().get("SNAKE.COM")));
        assertEquals(2, files.files().size());
        // Without the internet and after a restart
        offline = true;
        open(List.of(), List.of(), 5_000_000, 5_000_000);
        search();
        assertFalse(catalog.isReached());
        assertEquals("Ivan/Snake.Game", names());
        files = catalog.shelf("one").fetch(catalog.programs().getFirst()).get(10, TimeUnit.SECONDS);
        assertEquals("text", new String(files.files().get("README.TXT")));
        assertFalse(files.old());
    }

    @Test
    void asksOnlyForWhatHasChanged() throws Exception {
        snake();
        open(List.of(), List.of(), 5_000_000, 5_000_000);
        search();
        catalog.shelf("one").fetch(catalog.programs().getFirst()).get(10, TimeUnit.SECONDS);
        asked.clear();
        catalog.refresh();
        settle();
        assertFalse(asked.stream().anyMatch(a -> a.contains("api.github")), "too soon");
        search();
        assertFalse(asked.stream().anyMatch(a -> a.contains("Snake")), "nothing has changed");
        // A new version whose file is missing: the earlier one is still good
        repository("Ivan/Snake.Game", "2026-06-01T10:00:00Z", 4, "{\"name\":\"SNAKE\",\"title\":\"Eats pears\",\"version\":2,\"files\":[\"SNAKE2.COM\"]}");
        search();
        assertEquals("Eats pears", catalog.programs().getFirst().program().title());
        assertTrue(catalog.shelf("one").fetch(catalog.programs().getFirst()).get(10, TimeUnit.SECONDS).old());
        pages.put(RAW + "Ivan/Snake.Game/HEAD/SNAKE2.COM", new byte[] {1});
        Catalog.Fetched files = catalog.shelf("one").fetch(catalog.programs().getFirst()).get(10, TimeUnit.SECONDS);
        assertEquals("[SNAKE2.COM] false", files.files().keySet() + " " + files.old());
        // The author has taken the topic away
        repositories.clear();
        search();
        assertEquals("", names());
    }

    @Test
    void saysWhatIsWrong() throws Exception {
        repository("a/none", "2026-05-01T10:00:00Z", 0, "{\"name\":\"NONE\",\"title\":\"x\"}");
        repository("a/path", "2026-05-01T10:00:00Z", 0, "{\"name\":\"PATH\",\"title\":\"x\",\"files\":[\"../X.COM\"]}");
        repository("a/folder", "2026-05-01T10:00:00Z", 0, "{\"name\":\"FOLDER\",\"title\":\"x\",\"folder\":\"../../other\",\"files\":[\"X.COM\"]}");
        repository("a/device", "2026-05-01T10:00:00Z", 0, "{\"name\":\"CON\",\"title\":\"x\",\"files\":[\"X.COM\"]}");
        repository("a/json", "2026-05-01T10:00:00Z", 0, "hello");
        repository("a/list", "2026-05-01T10:00:00Z", 0, "{\"name\":\"LIST\",\"title\":\"x\",\"files\":[[\"X\",\"Y\"],{}]}");
        repository("a/big", "2026-05-01T10:00:00Z", 0, "{\"name\":\"BIG\",\"title\":\"x\",\"files\":{\"X.COM\":99999999}}");
        repository("a/bare", "2026-05-01T10:00:00Z", 0, "");
        pages.remove(RAW + "a/bare/HEAD/tactcraft.json");
        snake();
        open(List.of(), List.of(), 5_000_000, 5_000_000);
        search();
        assertEquals("Ivan/Snake.Game", names());
        for (String each : repositories.keySet()) {
            assertEquals(each.startsWith("a/"), catalog.problem(each) != null, each + ": " + catalog.problem(each));
        }
    }

    @Test
    void theOwnerOfTheServerDecides() throws Exception {
        snake();
        repository("Bad/One", "2026-05-01T10:00:00Z", 0, "{\"name\":\"ONE\",\"title\":\"x\",\"files\":[\"X.COM\"]}");
        repository("Olha/Two", "2026-05-01T10:00:00Z", 0, "{\"name\":\"TWO\",\"title\":\"x\",\"files\":[\"X.COM\"]}");
        open(List.of(), List.of("bad", "olha/two"), 5_000_000, 5_000_000);
        search();
        assertEquals("Ivan/Snake.Game", names());
        open(List.of("olha"), List.of(), 5_000_000, 5_000_000);
        search();
        assertEquals("Olha/Two", names());
        pages.put(RAW + "ostapyrih/TactCraft/main/blocked-software.txt", "# bad ones\nOLHA/two\n".getBytes(StandardCharsets.UTF_8));
        open(List.of(), List.of(), 5_000_000, 5_000_000);
        search();
        assertEquals("Bad/One Ivan/Snake.Game", names());
    }

    @Test
    void waitsWhenGitHubSaysSo() throws Exception {
        snake();
        open(List.of(), List.of(), 5_000_000, 5_000_000);
        search();
        refusal = new Web.Reply(403, Map.of("x-ratelimit-remaining", "0", "x-ratelimit-reset", String.valueOf(now / 1000 + 7200)), new byte[0]);
        search();
        assertEquals("Ivan/Snake.Game", names(), "what it knew");
        refusal = null;
        asked.clear();
        search();
        assertFalse(asked.stream().anyMatch(a -> a.contains("api.github")));
        now += 2 * 3_600_000;
        search();
        assertTrue(catalog.isReached());
    }

    @Test
    void dropsTheOldestWhenItIsFull() throws Exception {
        String big = "x".repeat(400);
        for (String name : List.of("ONE", "TWO", "THREE")) {
            repository("a/" + name, "2026-05-01T10:00:00Z", 0, "{\"name\":\"" + name + "\",\"title\":\"x\",\"files\":[\"X.COM\"]}", "X.COM", big);
        }
        open(List.of(), List.of(), 1000, 1000);
        search();
        for (Remote each : catalog.programs()) {
            now += 1000;
            catalog.shelf("one").fetch(each).get(10, TimeUnit.SECONDS);
        }
        offline = true;
        int kept = 0;
        for (Remote each : catalog.programs()) {
            try {
                catalog.shelf("one").fetch(each).get(10, TimeUnit.SECONDS);
                kept++;
            } catch (ExecutionException e) {
                assertEquals("ONE", each.program().name());
            }
        }
        assertEquals(2, kept);
    }

    @Test
    void eachArchiveHasAShelfOfItsOwn() throws Exception {
        String big = "x".repeat(400);
        for (String name : List.of("ONE", "TWO", "THREE")) {
            repository("a/" + name, "2026-05-01T10:00:00Z", 0, "{\"name\":\"" + name + "\",\"title\":\"x\",\"files\":[\"X.COM\"]}", "X.COM", big);
        }
        java.nio.file.Files.createDirectories(directory.resolve("old--one"));
        java.nio.file.Files.writeString(directory.resolve("old--one/.version"), "x");
        open(List.of(), List.of(), 2000, 1000);
        search();
        assertFalse(java.nio.file.Files.exists(directory.resolve("old--one")), "the common shelf of earlier versions");
        Shelf left = catalog.shelf("left"), right = catalog.shelf("right");
        for (Remote each : catalog.programs()) {
            now += 1000;
            left.fetch(each).get(10, TimeUnit.SECONDS);
        }
        right.fetch(catalog.programs().getFirst()).get(10, TimeUnit.SECONDS);
        offline = true;
        assertEquals(List.of(1, 2), List.of(kept(right), kept(left)));
        left.clear();
        settle();
        assertEquals(List.of(1, 0), List.of(kept(right), kept(left)));
    }

    private int kept(Shelf shelf) throws Exception {
        int kept = 0;
        for (Remote each : catalog.programs()) {
            try {
                shelf.fetch(each).get(10, TimeUnit.SECONDS);
                kept++;
            } catch (ExecutionException e) {
                // not there
            }
        }
        return kept;
    }

    @Test
    void callersSeeThemInTheMenu() throws Exception {
        snake();
        repository("Olha/other", "2026-05-02T10:00:00Z", 9, "{\"name\":\"SNAKE\",\"title\":\"Another one\",\"files\":[\"S.COM\"]}", "S.COM", "olha");
        repository("Olha/broken", "2026-05-02T10:00:00Z", 9, "{}");
        open(List.of(), List.of(), 5_000_000, 5_000_000);
        search();
        Library library = new Library(directory.resolve("own"), 4_000_000);
        ArchivePort port = new ArchivePort(library, catalog.shelf("port"), () -> now, () -> true, null);
        port.tick(ArchivePort.Kind.COMPUTER, false);  // plugs the cable in
        say(port, "");
        String list = say(port, "list");
        assertTrue(list.contains("SNAKE    Ivan         Eats apples") && list.contains("SNAKE    Olha         Another one"), list);
        assertTrue(say(port, "top").replaceFirst("(?s).*?SNAKE", "SNAKE").startsWith("SNAKE    Olha"));
        String several = say(port, "get snake");
        assertTrue(several.contains("  Olha/SNAKE"), several);
        assertTrue(say(port, "info ivan/snake").contains("github.com/Ivan/Snake.Game"));
        String broken = say(port, "info olha/broken");
        assertTrue(broken.contains("name: up to 8"), broken);
        String got = say(port, "get olha/snake");
        assertTrue(got.contains("Asking GitHub") && got.contains("1 file, 4 bytes"), got);
        assertTrue(port.isSending());
    }

    private static String say(ArchivePort port, String text) throws InterruptedException {
        port.receive((text + "\r").getBytes(StandardCharsets.ISO_8859_1));
        StringBuilder screen = new StringBuilder();
        for (int i = 0; i < 100; i++) {
            port.tick(ArchivePort.Kind.COMPUTER, false);
            screen.append(new String(port.takeOutput(480), StandardCharsets.ISO_8859_1));
            Thread.sleep(2);
        }
        return screen.toString();
    }

    @Test
    void theRealWebHasLimits() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            boolean away = exchange.getRequestURI().getPath().equals("/away");
            byte[] body = new byte[100_000];
            exchange.getResponseHeaders().set("Retry-After", "5");
            exchange.getResponseHeaders().set("Location", "/elsewhere");
            exchange.sendResponseHeaders(away ? 302 : 200, body.length);
            try (var out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        try (Web real = Web.real()) {
            URI address = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/x");
            Web.Reply reply = real.get(address, 100_000);
            assertEquals("200 100000 5", reply.status() + " " + reply.body().length + " " + reply.headers().get("retry-after"));
            assertThrows(IOException.class, () -> real.get(address, 99_999));
            assertEquals(302, real.get(address.resolve("/away"), 100_000).status());
        } finally {
            server.stop(0);
        }
    }
}
