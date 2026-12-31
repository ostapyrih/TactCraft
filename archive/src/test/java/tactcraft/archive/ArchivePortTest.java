package tactcraft.archive;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ArchivePortTest {
    @TempDir Path directory;
    private Library library;
    private ArchivePort port;
    private final StringBuilder screen = new StringBuilder();

    @BeforeEach
    void open() throws Exception {
        library = new Library(directory, 4_000_000);
        port = new ArchivePort(library, null, () -> 700_000_000_000L, () -> true, null);
    }

    private static byte[] noise(int size) {
        byte[] content = new byte[size];
        new Random(size).nextBytes(content);
        return content;
    }

    private void publish(String name) throws Exception {
        library.publish(name, "A game", "Ivan", "XT, CGA", 1, Map.of(name + ".COM", noise(1000)), "secret");
    }

    private void run(ArchivePort.Kind kind, boolean carrier, int ticks) {
        for (int i = 0; i < ticks; i++) {
            port.tick(kind, carrier);
            screen.append(new String(port.takeOutput(48), StandardCharsets.ISO_8859_1));
        }
    }

    private String say(String text) {
        screen.setLength(0);
        port.receive((text + "\r").getBytes(StandardCharsets.ISO_8859_1));
        run(ArchivePort.Kind.COMPUTER, false, 80);
        return screen.toString();
    }

    @Test
    void menuAtACable() throws Exception {
        publish("SNAKE");
        run(ArchivePort.Kind.COMPUTER, false, 20);
        assertEquals("", screen.toString(), "it speaks when spoken to");
        assertTrue(say("").contains("Programs by players: 1"));
        assertTrue(say("list").contains("SNAKE    A game"), screen.toString());
        assertTrue(say("find gam").contains("SNAKE"));
        assertTrue(say("games").contains("Nothing."), "a program is no cartridge");
        library.publish("CAVES", "Coins and a ghost", "Ivan", "The console", 1, java.util.Map.of("CAVES.NES", new byte[16]), "secret");
        assertTrue(say("games").contains("CAVES    Coins"), screen.toString());
        assertFalse(screen.toString().contains("SNAKE"));
        assertTrue(say("find zzz").contains("Nothing."));
        assertTrue(say("info snake").contains("By Ivan, version 1"));
        assertTrue(say("info ../x").contains("no such program"));
        assertTrue(say("get snake ../passwords.json").contains("no such file"));
        assertTrue(say("bye").contains("Goodbye!"));
        assertFalse(port.isBusy());
    }

    @Test
    void onlyTheOwnerDeletes() throws Exception {
        publish("SNAKE");
        run(ArchivePort.Kind.COMPUTER, false, 1);
        say("");
        say("delete snake");
        assertFalse(say("wrong").contains("wrong"), "a password is not shown");
        assertNotNull(library.get("SNAKE"));
        say("delete snake");
        assertTrue(say("secret").contains("Deleted."), screen.toString());
        assertTrue(new Library(directory, 1).programs().isEmpty());
    }

    @Test
    void silentCallersAreHungUpOn() {
        run(ArchivePort.Kind.TELEPHONE, false, 200);
        assertTrue(screen.toString().contains("S0=1"));
        port.receive("OK\r".getBytes(StandardCharsets.ISO_8859_1));
        screen.setLength(0);
        run(ArchivePort.Kind.TELEPHONE, false, 200);
        assertEquals("", screen.toString(), "once is enough");
        run(ArchivePort.Kind.TELEPHONE, true, 100);
        assertTrue(screen.toString().contains("ENDER ARCHIVE"));
        boolean dropped = false;
        for (int i = 0; i < 6 * 60 * 20 && !dropped; i++) {
            run(ArchivePort.Kind.TELEPHONE, true, 1);
            dropped = !port.isReady();
        }
        assertTrue(dropped);
    }

    @Test
    void libraryKeepsVersionsAndLimits() throws Exception {
        publish("SNAKE");
        publish("SNAKE");
        assertEquals(2, new Library(directory, 4_000_000).get("SNAKE").version());
        assertTrue(new Library(directory, 4_000_000).isOwner("SNAKE", "secret"));
        assertThrows(Library.Refusal.class, () -> library.publish("BIG", "t", "a", "n", 1, Map.of("A", new byte[Library.LARGEST_PROGRAM + 1]), "p"));
        assertThrows(Library.Refusal.class, () -> new Library(directory, 1500).publish("B", "t", "a", "n", 1, Map.of("A", new byte[900]), "p"));
        for (String bad : List.of("..", "A/B", "CON", "NUL.TXT", "a.com", "TOOLONGNAME", "A.B.C", "")) {
            assertFalse(Program.isFileName(bad), bad);
        }
        Files.writeString(directory.resolve("SNAKE/tactcraft.json"), "{\"name\":\"SNAKE\"");
        assertNull(new Library(directory, 1).get("SNAKE"), "a broken one is left out");
    }

    /** Both ends in Java, with lost and broken characters. */
    @Test
    void transfersSurviveABadLine() {
        for (int size : new int[] {0, 1, 128, 1025, 20_000}) {
            var there = new java.io.ByteArrayOutputStream();
            var back = new java.io.ByteArrayOutputStream();
            Random random = new Random(size);
            var sending = new Transfer.Sending(there::writeBytes, List.of(new Transfer.Named("A.DAT", noise(size))), 7);
            var receiving = new Transfer.Receiving(back::writeBytes, 30_000);
            Frames a = new Frames(), b = new Frames();
            for (int i = 0; i < 40_000 && (sending.state() == Transfer.State.RUNNING || receiving.state() == Transfer.State.RUNNING); i++) {
                pass(there, b, receiving, random);
                pass(back, a, sending, random);
                sending.tick(true);
                receiving.tick(true);
            }
            assertEquals(Transfer.State.DONE, sending.state(), "size " + size);
            assertEquals(Transfer.State.DONE, receiving.state(), "size " + size);
            assertArrayEquals(noise(size), receiving.file().content());
        }
    }

    private static void pass(java.io.ByteArrayOutputStream from, Frames frames, Transfer to, Random random) {
        byte[] all = from.toByteArray();
        from.reset();
        for (byte value : all) {
            byte[] frame = frames.take((value & 0xFF) ^ (random.nextInt(1500) == 0 ? 4 : 0));
            Frames.Message message = frame == null ? null : Frames.read(frame);
            if (message != null) {
                to.receive(message);
            }
        }
    }

    /** What REPO.COM does, over a modem: a directory with one file and nothing to remember. */
    private String repo(ArchivePort.Kind kind, String command) {
        List<Frames.Message> questions = new java.util.ArrayList<>();
        StringBuilder text = new StringBuilder();
        Frames frames = new Frames();
        int last = 0;
        port.receive(Frames.write(new Frames.Message('G', 77, 0, command.getBytes(StandardCharsets.US_ASCII))));
        for (int i = 0; i < 4000; i++) {
            port.tick(kind, kind == ArchivePort.Kind.TELEPHONE);
            for (byte b : port.takeOutput(kind == ArchivePort.Kind.RADIO ? 6 : 48)) {
                byte[] frame = frames.take(b & 0xFF);
                Frames.Message message = frame == null ? null : Frames.read(frame);
                if (message == null || message.session() != 77 || message.number() == last) {
                    continue;
                }
                last = message.number();
                questions.add(message);
                if (kind == ArchivePort.Kind.RADIO) {
                    assertTrue(message.data().length <= 128);
                }
                String data = new String(message.data(), StandardCharsets.ISO_8859_1);
                byte[] answer = switch (message.type()) {
                    case 'F', 'W', 'M' -> new byte[] {1};
                    default -> new byte[0];
                };
                text.append(message.type() == 'T' ? data : message.type() == 'Z' ? data.substring(1) : "");
                port.receive(Frames.write(new Frames.Message('A', 77, last, answer)));
                if (message.type() == 'Z') {
                    return text.toString();
                }
            }
        }
        return "no end: " + text + questions.size();
    }

    @Test
    void repoWorksInACallAndOnTheAir() {
        try (Catalog catalog = new Catalog(directory.resolve("catalog"), new FakeGitHub(), System::currentTimeMillis,
                new Catalog.Settings("tactcraft-software", List.of(), List.of(), 1_000_000, 1_000_000))) {
            port = new ArchivePort(library, catalog.shelf("port"), () -> 700_000_000_000L, () -> true, null);
            run(ArchivePort.Kind.TELEPHONE, false, 200);
            port.receive("OK\r".getBytes(StandardCharsets.ISO_8859_1));
            run(ArchivePort.Kind.TELEPHONE, true, 100);
            assertTrue(repo(ArchivePort.Kind.TELEPHONE, "").contains("REPO LOGOUT"));
            run(ArchivePort.Kind.TELEPHONE, true, 20);
            assertTrue(port.isBusy() && port.isReady(), "the call goes on");
            screen.setLength(0);
            port.receive("\rlist\r".getBytes(StandardCharsets.ISO_8859_1));
            run(ArchivePort.Kind.TELEPHONE, true, 80);
            assertTrue(screen.toString().contains("Nothing") || screen.toString().contains("no programs") || screen.toString().contains("> "), screen.toString());

            run(ArchivePort.Kind.RADIO, false, 200);
            assertTrue(repo(ArchivePort.Kind.RADIO, "").contains("REPO LOGOUT"));
            run(ArchivePort.Kind.RADIO, false, 20);
            assertFalse(port.isBusy(), "free for others");
            assertTrue(repo(ArchivePort.Kind.RADIO, "status").contains("has no repository"));
        }
    }
}
