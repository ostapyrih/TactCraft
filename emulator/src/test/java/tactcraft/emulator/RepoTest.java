package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tactcraft.archive.ArchivePort;
import tactcraft.archive.Catalog;
import tactcraft.archive.FakeGitHub;
import tactcraft.archive.GitHub;
import tactcraft.archive.Library;
import tactcraft.archive.Publisher;

/** The real REPO.COM at the port of an ender archive, with a GitHub of our own. */
class RepoTest {
    @TempDir Path directory;
    private final FakeGitHub web = new FakeGitHub();
    private final List<Publisher.Task> seen = java.util.Collections.synchronizedList(new ArrayList<>());
    private Catalog catalog;
    private Library library;
    private ArchivePort port;
    private Console c;
    private int lose, count;

    @BeforeEach
    void boot() throws Exception {
        catalog = new Catalog(directory.resolve("catalog"), web, System::currentTimeMillis,
                new Catalog.Settings("tactcraft-software", List.of(), List.of(), 8_000_000, 8_000_000));
        GitHub game = new GitHub(web, directory.resolve("home/github.json"), System::currentTimeMillis, ms -> { });
        library = new Library(directory.resolve("library"), 4_000_000);
        port = new ArchivePort(library, catalog.shelf("port"), () -> 700_000_000_000L, () -> true, web.yes(game, seen));
        c = new Console(new Machine(new Machine.Config(Machine.XT_SPEED, 640, VideoCard.CGA,
                List.of(FloppyType.F360K, FloppyType.F360K), List.of(), List.of(IoPort.COM1), new byte[128],
                () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
        c.machine.insertFloppy(0, new MemoryDisk(FloppyType.F360K.geometry(), Files.readAllBytes(Path.of(System.getProperty("freedos.image"))), true));
        c.machine.insertFloppy(1, new MemoryDisk(FloppyType.F360K.geometry(),
                Files.readAllBytes(Path.of(System.getProperty("software"), "dev.img")), false));
        c.await("Press any key", 60);
        c.press(0x01);
        c.await("A:\\>", 30);
        c.type("b:\rcls\r");
        c.run(40);
        type("md s\rcd s\rcls\r");
        run(40);
    }

    @AfterEach
    void close() { catalog.close(); }

    private void run(int ticks) {
        for (int i = 0; i < ticks; i++) {
            c.run(1);
            var data = new java.io.ByteArrayOutputStream();
            c.machine.takeSerial(IoPort.COM1).stream().filter(e -> e.kind() == SerialEvent.Kind.DATA).forEach(e -> {
                if (lose == 0 || ++count % lose != 0) {
                    data.write(e.value());
                }
            });
            port.receive(data.toByteArray());
            port.tick(ArchivePort.Kind.COMPUTER, false);
            List<SerialEvent> events = new ArrayList<>();
            events.add(SerialEvent.lines(0, SerialEvent.DSR | SerialEvent.CTS));
            for (byte b : port.takeOutput(48)) {
                events.add(SerialEvent.data(0, b & 0xFF, 12, 3));
            }
            c.machine.receiveSerial(IoPort.COM1, events);
        }
    }

    private void await(String text, int seconds) throws InterruptedException {
        for (int i = 0; i < seconds * 20 && !c.screen().contains(text); i++) {
            run(1);
            if (i % 20 == 0) {
                Thread.sleep(1);  // the other threads
            }
        }
        assertTrue(c.screen().contains(text), "no " + text + "\n" + c.screen());
    }

    private void type(String text) {
        for (char each : text.toCharArray()) {
            c.type(String.valueOf(each));
            run(2);
        }
    }

    private static byte[] ascii(String text) { return text.getBytes(StandardCharsets.US_ASCII); }

    private void create() throws Exception {
        type("..\\repo login\r");
        await("Ender archive: at the other end of the cable.", 20);
        await("Your name in Minecraft:", 20);
        type("Iv an\r");
        await("no name of a player", 20);
        type("Ivan_7\r");
        await("Hello, Ivan!", 30);
        type("cls\r..\\repo new snake\r");
        await("One line about it", 20);
        type("Eats apples\r");
        await("What does it need", 20);
        type("\r");
        await("github.com/Ivan/snake is ready", 60);
    }

    @Test
    void aProgramGoesOutAndComesBack() throws Exception {
        create();
        assertEquals(List.of("tactcraft-software"), web.topics("Ivan/snake"));
        type("cls\rcopy ..\\hello.asm\recho One>a.txt\r");
        run(60);
        type("cls\r..\\repo status\r");
        await("new      HELLO.ASM", 30);
        lose = 700;
        type("..\\repo commit \"First one\"\r");
        await("Done.", 120);
        lose = 0;
        assertEquals("First one", web.messages("Ivan/snake").getLast());
        assertArrayEquals(Files.readAllBytes(Path.of("src/main/dos/dev/hello.asm")), new String(web.files("Ivan/snake").get("HELLO.ASM"),
                StandardCharsets.ISO_8859_1).replace("\r\n", "\n").getBytes(StandardCharsets.ISO_8859_1));
        assertEquals("One\r\n", new String(web.files("Ivan/snake").get("A.TXT"), StandardCharsets.US_ASCII));
        assertFalse(web.files("Ivan/snake").keySet().stream().anyMatch(f -> f.startsWith("REPO")));
        type("cls\r..\\repo status\r");
        await("Nothing has changed here.", 30);

        // The same file here and there
        byte[] big = new byte[9000];
        new Random(1).nextBytes(big);
        web.push("Ivan/snake", "By hand", "A.TXT", ascii("Two\r\n"));
        web.push("Ivan/snake", "By hand", "NEW.DAT", big);
        web.push("Ivan/snake", "By hand", "HELLO.ASM", null);
        type("cls\recho Three>a.txt\r");
        run(40);
        type("..\\repo commit x\r");
        await("First: REPO PULL", 60);
        type("cls\r..\\repo pull\r");
        await("lose yours (Y/N)?", 60);
        type("n\r");
        await("newest version of", 60);
        assertTrue(c.screen().contains("stays yours") && c.screen().contains("HELLO.ASM"), c.screen());
        type("cls\r..\\repo status\r");
        await("changed  A.TXT", 30);
        assertFalse(c.screen().contains("NEW.DAT"), c.screen());
        type("cls\r..\\repo log\r");
        await("First one", 30);

        // Somebody else takes it
        type("cls\rcd ..\rmd t\rcd t\r");
        type("..\\repo get ivan/snake\r");
        await("newest version of", 90);
        type("cls\rtype a.txt\r");
        await("Two", 20);
        type("..\\repo logout\r");
        await("The key is deleted.", 20);
    }

    @Test
    void programsFromTheArchive() throws Exception {
        library.publish("CAVE", "Dark and deep", "Olha", "XT", 0, java.util.Map.of("CAVE.TXT", ascii("Bats\r\n")), "x");
        web.push("Ivan/snake", "x", "SNAKE.TXT", ascii("Hiss\r\n"));
        web.push("Ivan/snake", "x", "tactcraft.json", ascii("{\"name\":\"SNAKE\",\"title\":\"Eats apples\",\"files\":[\"SNAKE.TXT\"]}"));
        type("..\\repo list\r");
        await("Dark and deep", 20);
        run(100);
        type("cls\r..\\repo list ivan\r");
        await("Ivan/snake", 20);
        assertFalse(c.screen().contains("CAVE"), c.screen());
        type("cls\r..\\repo get cave\r");
        await("The files are here.", 20);
        type("cls\rtype cave.txt\r");
        await("Bats", 20);
        type("cls\recho x>cave.txt\r..\\repo get cave\r");
        await("Replace it (Y/N)?", 20);
        type("n\r");
        await("The files are here.", 20);
        type("cls\rmd g\rcd g\r..\\..\\repo get snake\r");
        await("newest version of Ivan/snake", 30);
        // Without internet from what the archive has kept
        web.stop(true);
        type("cls\rcd ..\rmd h\rcd h\r..\\..\\repo get ivan/snake\r");
        await("copy that the archive has kept", 30);
        await("The files are here.", 30);
        type("cls\rtype snake.txt\r");
        await("Hiss", 20);
    }

    @Test
    void saysWhyNot() throws Exception {
        type("..\\repo\r");
        await("REPO LOGOUT", 20);
        type("cls\r..\\repo status\r");
        await("has no repository", 20);
        type("cls\r..\\repo get olena/none\r");
        await("no such repository", 20);
        web.push("Olena/none", "x", "readme.md", new byte[0]);
        type("cls\r..\\repo get Olena/none\r");
        await("no good tactcraft.json", 20);
        assertTrue(seen.isEmpty());
        type("cls\rset archive=COM3\r..\\repo\r");
        await("no such port", 20);
        type("cls\rset archive=\r");
        // Esc in the middle of a question
        type("..\\repo login\r");
        await("Your name in Minecraft", 20);
        c.press(0x01);
        await("Stopped", 20);
        type("cls\r..\\repo\r");
        await("REPO LOGOUT", 20);
    }
}
