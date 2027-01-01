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
        type("md snake\rcd snake\rcls\r");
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
        await("for computers (G/P)?", 20);
        type("p\r");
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
        await("Here is something to begin with", 20);
        type("cls\rdel snake.bas\rcopy ..\\hello.asm\recho One>a.txt\r");
        run(60);
        type("cls\r..\\repo status\r");
        await("new      HELLO.ASM", 30);
        lose = 700;
        type("..\\repo commit \"First one\"\r");
        await("Done.", 120);
        lose = 0;
        assertEquals("First one", web.messages("Ivan/snake").getLast());
        assertArrayEquals(Files.readAllBytes(Path.of("src/main/dos/dev/hello.asm")), new String(web.files("Ivan/snake").get("src/HELLO.ASM"),
                StandardCharsets.ISO_8859_1).replace("\r\n", "\n").getBytes(StandardCharsets.ISO_8859_1));
        assertEquals("One\r\n", new String(web.files("Ivan/snake").get("dist/A.TXT"), StandardCharsets.US_ASCII));
        assertFalse(web.files("Ivan/snake").keySet().stream().anyMatch(f -> f.contains("REPO")));
        type("cls\r..\\repo status\r");
        await("Nothing has changed here.", 30);

        // The same file here and there
        byte[] big = new byte[9000];
        new Random(1).nextBytes(big);
        web.push("Ivan/snake", "By hand", "dist/A.TXT", ascii("Two\r\n"));
        web.push("Ivan/snake", "By hand", "dist/NEW.DAT", big);
        web.push("Ivan/snake", "By hand", "src/HELLO.ASM", null);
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

    /** A computer with a hard disk, and a floppy in drive A. */
    private void bootHard(String floppy) throws Exception {
        byte[] image = Files.readAllBytes(Path.of(System.getProperty("software"), "../freedos/palmtop.img"));
        MemoryDisk disk = new MemoryDisk(DiskGeometry.PALMTOP_2MB, java.util.Arrays.copyOf(image, 122 * 2 * 17 * 512), false);
        c = new Console(new Machine(new Machine.Config(Processor.I80286, Machine.AT_SPEED, 640, VideoCard.CGA,
                List.of(FloppyType.F360K), List.of(disk), List.of(IoPort.COM1), new byte[128], () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
        c.await("C:\\>", 90);
        floppy(floppy);
    }

    private void floppy(String name) throws Exception {
        c.machine.insertFloppy(0, new MemoryDisk(FloppyType.F360K.geometry(), Files.readAllBytes(Path.of(System.getProperty("software"), name)), false));
        type("cls\ra:\rinstall\r");
        await("Installed.", 60);
        type("c:\rcls\r");
        run(20);
    }

    @Test
    void aProgramIsBuiltAndInstalled() throws Exception {
        bootHard("dev.img");
        type("repo login\r");
        await("Your name in Minecraft:", 20);
        type("Ivan\r");
        await("Hello, Ivan!", 30);
        type("cls\rrepo new cave\r");
        await("for computers (G/P)?", 20);
        type("p\r");
        await("One line about it", 20);
        type("Dark and deep\r");
        await("What does it need", 20);
        type("\r");
        await("EDIT CAVE.BAS", 60);
        type("cls\recho Bats>cave.txt\r");
        await("C:\\CAVE>", 10);
        type("repo build\r");
        await("It is ready.", 60);
        // What does not work does not go out
        type("cls\recho FOR>cave.bas\rrepo commit \"First\"\r");
        await("nothing was sent", 60);
        type("cls\recho PRINT \"Drip drop\">cave.bas\rrepo commit \"First\"\r");
        await("Done.", 90);
        assertEquals(java.util.Set.of("src/CAVE.BAS", "dist/CAVE.COM", "dist/CAVE.TXT", "tactcraft.json", "README.md"), web.files("Ivan/cave").keySet());
        String manifest = new String(web.files("Ivan/cave").get("tactcraft.json"), StandardCharsets.US_ASCII);
        assertTrue(manifest.contains("\"program\"") && manifest.contains("CAVE.COM") && !manifest.contains("CAVE.BAS"), manifest);

        // Somebody else installs it, and has Vikna
        close();
        catalog = new Catalog(directory.resolve("catalog2"), web, System::currentTimeMillis,
                new Catalog.Settings("tactcraft-software", List.of(), List.of(), 8_000_000, 8_000_000));
        port = new ArchivePort(library, catalog.shelf("port"), () -> 700_000_000_000L, () -> true, web.yes(null, seen));
        bootHard("dev.img");
        type("copy a:edit.com c:\\freedos\\vikna.com\r");
        run(40);
        type("cls\rrepo list\r");
        await("Ivan/cave", 30);
        type("cls\rrepo install cave\r");
        await("Type CAVE to start it from anywhere.", 60);
        assertTrue(c.screen().contains("Vikna has an icon"), c.screen());
        type("cls\rcd \\basic\rcave\r");
        await("Drip drop", 20);
        type("cls\rtype \\freedos\\vikna.ini\rdir /b \\cave\r");
        await("C:\\CAVE\\CAVE.COM", 20);
        run(20);
        assertFalse(c.screen().contains("CAVE.BAS"), c.screen());
        // Again, with one icon still
        type("cls\rcd \\\rrepo install ivan/cave\r");
        await("Type CAVE to start it", 60);
        type("cls\rtype \\freedos\\vikna.ini\r");
        run(40);
        assertEquals(1, c.screen().split("CAVE.COM", -1).length - 1, c.screen());
        // And looks how it is made
        type("cls\rmd \\src\rcd \\src\rrepo source cave\r");
        await("EDIT CAVE.BAS shows it", 60);
        assertEquals("", web.files("Ivan/cave").keySet().stream().filter(f -> f.contains("REPO")).findAny().orElse(""));
        await("C:\\SRC\\CAVE>", 10);
        type("cls\rtype cave.bas\r");
        await("PRINT", 10);
    }

    @Test
    void aGameIsBuiltAndInstalled() throws Exception {
        bootHard("gamedev.img");
        type("repo login\r");
        await("Your name in Minecraft:", 20);
        type("Ivan\r");
        await("Hello, Ivan!", 30);
        type("cls\rcd \\games\rshare caves\r");
        await("Your name in Minecraft (Enter: Ivan)", 30);
        type("\r");
        await("One line about it", 30);
        type("Coins and a ghost\r");
        await("Done.", 120);
        assertEquals(java.util.Set.of("src/CAVES.BAS", "src/CAVES.SNG", "dist/CAVES.NES", "tactcraft.json", "README.md"), web.files("Ivan/caves").keySet());
        type("cls\rmd \\x\rcd \\x\rrepo new worm\r");
        await("for computers (G/P)?", 20);
        type("g\r");
        await("One line about it", 20);
        type("Wriggles\r");
        await("GAME shows it and plays it", 60);
        type("cls\rrepo commit One\r");
        await("Done.", 120);
        assertTrue(web.files("Ivan/worm").containsKey("dist/WORM.NES") && web.files("Ivan/worm").containsKey("src/WORM.BAS"));

        type("cls\rdel \\games\\caves.nes\rrepo install Ivan/caves\r");
        await("It is in C:\\GAMES. There TRY CAVES.NES", 150);
        type("cls\rdir /b \\games\\caves.*\r");
        await("CAVES.NES", 20);
        type("cls\rcd \\x\rrepo source Ivan/caves\r");
        await("GAME opens it.", 150);
        type("cls\rgame\r");
        await("CAVES      BASIC", 20);
    }

    /** On a computer with floppies only, and with an installer by the author. */
    @Test
    void anInstallerRunsOnlyWhenPeopleSayYes() throws Exception {
        library.publish("TOOL", "Does things", "Olha", "XT", 0, java.util.Map.of("TOOL.BAT", ascii("@echo Tooling\r\n"),
                "INSTALL.BAT", ascii("@echo off\r\necho Hammer>HAMMER.TXT\r\necho All set\r\n")), "x");
        type("..\\repo source tool\r");
        await("has not put the source there", 20);
        type("cls\r..\\repo install tool\r");
        await("Run it now (Y/N)?", 40);
        assertTrue(c.screen().contains("To start it: CD B:\\TOOL and TOOL"), c.screen());
        type("n\r");
        await("B:\\SNAKE>", 20);
        type("cls\rdir /b \\tool\r");
        await("TOOL.BAT", 20);
        assertFalse(c.screen().contains("HAMMER"), c.screen());
        type("cls\r..\\repo install tool\r");
        await("Run it now (Y/N)?", 40);
        type("y\r");
        await("All set", 30);
        type("cls\rdir /b \\tool\r");
        await("HAMMER.TXT", 20);
        run(20);
        assertTrue(c.screen().strip().endsWith("B:\\SNAKE>"), c.screen());
    }
}
