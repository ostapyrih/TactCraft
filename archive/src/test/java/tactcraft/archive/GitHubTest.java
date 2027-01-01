package tactcraft.archive;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GitHubTest {
    @TempDir Path home;
    private final FakeGitHub web = new FakeGitHub();
    private long now = 1_000_000_000_000L;
    private GitHub game;

    @BeforeEach
    void open() { game = new GitHub(web, home.resolve(".tactcraft/github.json"), () -> now, ms -> now += ms); }

    private String problem(org.junit.jupiter.api.function.Executable what) { return assertThrows(Publisher.Problem.class, what).getMessage(); }

    private String snake() throws Exception {
        game.login(code -> { }, () -> false);
        return game.create(new Publisher.Create("snake", "SNAKE", "Eats apples", "XT, CGA", "program"));
    }

    @Test
    void theKeyStaysInOneFile() throws Exception {
        assertEquals("Log in first: REPO LOGIN", problem(() -> game.create(new Publisher.Create("snake", "SNAKE", "Eats", "XT", "program"))));
        web.hesitates = 3;
        StringBuilder shown = new StringBuilder();
        assertEquals("Ivan", game.login(code -> shown.append(code.code()).append(' ').append(code.address()), () -> false));
        assertEquals("ABCD-1234 https://github.com/login/device", shown.toString());
        Path file = home.resolve(".tactcraft/github.json");
        assertTrue(Files.readString(file).contains("KEY1"));
        assertEquals("[OWNER_READ, OWNER_WRITE]", new java.util.TreeSet<>(Files.getPosixFilePermissions(file)).toString());
        // After a restart and a day the key is another one
        open();
        assertEquals("Ivan", game.login());
        now += 24 * 3_600_000L;
        game.create(new Publisher.Create("snake", "SNAKE", "Eats", "XT", "program"));
        assertTrue(Files.readString(file).contains("KEY2"));
        // A second login needs no page
        web.asked.clear();
        assertEquals("Ivan", game.check());
        assertEquals("[GET https://api.github.com/user]", web.asked.toString());
        game.logout();
        assertNull(game.check());
        assertFalse(Files.exists(file));
        assertNull(game.login());
        assertEquals("You stopped it.", problem(() -> game.login(code -> { }, () -> true)));
    }

    @Test
    void aCommitIsOneAndNeverOverwrites() throws Exception {
        String[] made = snake().split(" ");
        assertEquals("Ivan/snake", made[0]);
        assertEquals(List.of("tactcraft-software"), web.topics("Ivan/snake"));
        String first = game.commit(new Publisher.Commit(made[0], made[1], "First", Map.of("dist/SNAKE.COM", new byte[] {1}, "dist/SNAKE.TXT", new byte[] {2}, "src/SNAKE.ASM", new byte[] {9}), List.of()));
        Remote read = Remote.read("Ivan", "snake", "x", 0, 0, new String(web.files("Ivan/snake").get("tactcraft.json"), StandardCharsets.UTF_8));
        assertEquals("[SNAKE.COM, SNAKE.TXT] 1", read.program().files().keySet() + " " + read.version());
        // Its author hides a source and adds a field of their own; both stay
        web.push("Ivan/snake", "By hand", "tactcraft.json", "{\"name\":\"SNAKE\",\"title\":\"Eats\",\"version\":\"1.5\",\"mine\":7,\"folder\":\"dist\",\"files\":[\"SNAKE.COM\"]}".getBytes(StandardCharsets.UTF_8));
        assertEquals("There is a newer version on GitHub. First: REPO PULL",
                problem(() -> game.commit(new Publisher.Commit(made[0], first, "Second", Map.of("dist/SNAKE.COM", new byte[] {3}), List.of()))));
        assertArrayEquals(new byte[] {1}, web.files("Ivan/snake").get("dist/SNAKE.COM"));
        String head = web.send(new Http.Request("GET", java.net.URI.create("https://api.github.com/repos/Ivan/snake/git/ref/heads/main"),
                Map.of("Authorization", "Bearer KEY1"), null)).body().replaceAll(".*\"([0-9a-f]{40})\".*", "$1");
        game.commit(new Publisher.Commit(made[0], head, "Second", Map.of("dist/SNAKE.TXT", new byte[] {4}, "dist/LEVEL.DAT", new byte[] {5}), List.of("dist/SNAKE.COM")));
        String manifest = new String(web.files("Ivan/snake").get("tactcraft.json"), StandardCharsets.UTF_8);
        assertTrue(manifest.contains("\"mine\": 7") && manifest.contains("1.5") && manifest.contains("LEVEL.DAT") && !manifest.contains("SNAKE.TXT")
                && !manifest.contains("SNAKE.COM"), manifest);
        assertFalse(web.files("Ivan/snake").containsKey("dist/SNAKE.COM"));
        assertTrue(web.files("Ivan/snake").containsKey("README.md"));
    }

    @Test
    void tasksTravel() throws Exception {
        var commit = (Publisher.Commit) Tasks.read(Tasks.write(new Publisher.Commit("Ivan/snake", "0", "Fast", Map.of("A.COM", new byte[] {1, 2}), List.of("B.COM"))));
        assertEquals("Ivan/snake 0 Fast [A.COM] [B.COM]", commit.address() + " " + commit.base() + " " + commit.message() + " " + commit.files().keySet() + " " + commit.deleted());
        assertArrayEquals(new byte[] {1, 2}, commit.files().get("A.COM"));
        for (var task : List.of(new Publisher.Login(), new Publisher.Logout(), new Publisher.Create("snake", "SNAKE", "Eats", "XT", "program"))) {
            assertEquals(task, Tasks.read(Tasks.write(task)));
        }
        assertThrows(java.io.IOException.class, () -> Tasks.read(new byte[] {3, 0, 0, 0, 0, 0, 0, 1, 0, 1, 'A', 127, 0, 0, 0}));
    }

    /** A server may ask for anything. */
    @Test
    void doesOnlyWhatRepoNeeds() throws Exception {
        String[] made = snake().split(" ");
        for (String path : List.of(".github/workflows/X.YML", "../X.COM", "/X.COM", "A//X.COM", "tactcraft.json", "a b/X.COM", "x.html")) {
            assertEquals("That is not allowed.", problem(() -> game.commit(new Publisher.Commit(made[0], made[1], "x", Map.of(path, new byte[1]), List.of()))), path);
            assertEquals("That is not allowed.", problem(() -> game.commit(new Publisher.Commit(made[0], made[1], "x", Map.of(), List.of(path)))), path);
        }
        for (String address : List.of("Ivan/../x", "Ivan", "Ivan/snake/x", "Ivan/snake?x", "Ivan/..")) {
            assertEquals("That is not allowed.", problem(() -> game.commit(new Publisher.Commit(address, made[1], "x", Map.of("A", new byte[1]), List.of()))), address);
        }
        web.push("Olena/cave", "x", "tactcraft.json", "{}".getBytes(StandardCharsets.UTF_8));
        assertEquals("You have a repository with this name already.", problem(() -> game.create(new Publisher.Create("snake", "SNAKE", "Eats", "XT", "program"))));
        web.installed = false;
        assertThrows(GitHub.NotInstalled.class, () -> game.create(new Publisher.Create("worm", "WORM", "Eats", "XT", "program")));
        assertThrows(java.io.IOException.class, () -> Http.real().send(new Http.Request("GET", java.net.URI.create("https://example.com/"), Map.of(), null)));
    }
}
