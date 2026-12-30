package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Novak NetWork: the kernel on a server that FreeDOS was installed on. */
class NovakTest {
    private static final byte[] SERVER = {0, 0, 0x1B, 1, 2, 3}, CLIENT = {0, 0, 0x1B, 1, 2, 9};
    private static final int ALT = 0x38, ESC = 0x01, ENTER = 0x1C, HOME = 0x47, END = 0x4F, RIGHT = 0x4D;

    private static Machine machine(int memory, IoPort card, Disk... disks) {
        Machine m = new Machine(new Machine.Config(Processor.I80386, Machine.SPEED_386, memory, VideoCard.VGA, List.of(FloppyType.F1440K),
                List.of(disks), List.of(card), new byte[128], () -> LocalDateTime.of(1993, 5, 24, 10, 30, 15)));
        m.setNetworkAddress(card, SERVER);
        m.setNetworkCable(card, true);
        return m;
    }

    private static MemoryDisk floppy(String property, String file) throws Exception {
        String folder = System.getProperty(property);
        return new MemoryDisk(FloppyType.F720K.geometry(), Files.readAllBytes(file == null ? Path.of(folder.replace(".img", "_720.img")) : Path.of(folder, file)), true);
    }

    private static Console freeDos(Machine machine) throws Exception {
        Console c = new Console(machine);
        c.machine.insertFloppy(0, floppy("freedos.image", null));
        c.await("Press any key", 60);
        c.press(ENTER);
        c.await("restart now. Leave the floppy in the drive.\nPress any key", 120);
        c.press(ENTER);
        c.await("Press any key to restart", 400);
        c.machine.insertFloppy(0, null);
        c.press(ENTER);
        c.await("C:\\>", 90);
        return c;
    }

    /** FreeDOS on the first disk, an empty volume on the second, and the server. */
    private static Console install(Disk first, Disk second) throws Exception {
        Console c = freeDos(machine(16384, IoPort.NET_FIRST_16, first, second));
        c.type("fdisk /auto 2\r");
        c.run(200);
        c.restart();
        c.await("C:\\>", 90);
        c.type("cls\rformat d: /q /u /v:DATA\r");
        c.await("YES", 60);
        c.type("YES\r");
        c.await("Serial Number", 60);
        c.run(100);
        c.machine.insertFloppy(0, floppy("software", "novak.img"));
        c.type("cls\ra:\rinstall\r");
        c.await("type SERVER", 30);
        c.type("c:\rcls\rserver\r");
        return c;
    }

    /** Somebody asks who is there. */
    private static void assertAnswers(Console c, IoPort card) {
        byte[] find = new byte[60];
        Arrays.fill(find, 0, 6, (byte) -1);
        System.arraycopy(CLIENT, 0, find, 6, 6);
        System.arraycopy(new byte[] {(byte) 0x88, (byte) 0xB5, 'N', 'V', 1, 1}, 0, find, 12, 6);
        for (int i = 0; i < 200; i++) {  // more than the ring of the card holds
            c.machine.takeFrames(card);
            c.machine.receiveFrames(card, List.of(new EthernetFrame(0, find)));
            c.run(1);
            byte[] answer = c.machine.takeFrames(card).getFirst().data();
            assertArrayEquals(CLIENT, Arrays.copyOf(answer, 6));
            assertEquals(2, answer[17]);
            assertEquals("NOVAK_1", new String(answer, 18, 7, StandardCharsets.US_ASCII));
        }
    }

    @Test
    void startsFromDosAndKeepsItsFiles(@TempDir Path folder) throws Exception {
        try (FileDisk first = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("c.img"));
             FileDisk second = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("d.img"))) {
            Console c = install(first, second);
            c.await("File server name:", 20);
            c.type("Novak 1\r");
            c.await("Password for the user SUPERVISOR:", 10);
            c.type("boss\r");
            c.await("Mounting volume VOL1", 30);
            c.await("address 00:00:1B:01:02:03", 30);
            c.await("NOVAK_1:", 20);
            c.type("volumes\r");
            c.await("VOL1", 10);
            c.run(20);

            assertAnswers(c, IoPort.NET_FIRST_16);

            // Asleep, it costs next to nothing. A world that is saved meanwhile goes on.
            c.run(20);
            long before = c.executed;
            c.run(200);
            long perTick = (c.executed - before) / 200;
            assertTrue(perTick < Machine.SPEED_386 / 20 / 50, "idle takes " + perTick);

            ByteArrayOutputStream saved = new ByteArrayOutputStream();
            c.machine.save(saved);
            c = new Console(machine(16384, IoPort.NET_FIRST_16, first, second));
            c.machine.load(new ByteArrayInputStream(saved.toByteArray()));

            c.machine.key(ALT);
            c.press(ESC);
            c.machine.key(ALT | 0x80);
            c.await("Processor busy", 5);
            c.run(60);
            c.press(ESC);
            c.type("load ne2000\rconfig\r");
            c.await("200 received", 5);

            c.type("down\r");
            c.await("The server is down", 10);
            c.type("exit\r");
            c.await("TactBIOS", 10);
            c.await("C:\\>", 90);
            c.type("cls\rtype c:\\novak\\sys\\system\\server.log\r");
            c.await("Server NOVAK_1 went down", 20);

            // The next start asks nothing
            c.type("cls\rserver\r");
            c.await("NOVAK_1:", 60);

            // Little memory, and an old card in the other place
            c = new Console(machine(2048, IoPort.NET_SECOND, first, second));
            c.await("C:\\>", 90);
            c.type("cls\rserver\r");
            c.await("There is no network card at port 300", 60);
            c.type("load ne1000 port=340 int=9\r");
            c.await("address 00:00:1B:01:02:03", 10);
            assertAnswers(c, IoPort.NET_SECOND);
            c.type("config\r");
            c.await("200 received, 200 sent, 0 lost", 10);
        }
    }

    // ---- Drive F: ----

    private final List<Console> cable = new ArrayList<>();

    private int loss;       // one frame in so many does not arrive
    private int frames;

    private void run(int ticks) {
        for (int i = 0; i < ticks; i++) {
            cable.forEach(c -> c.run(1));
            for (Console from : cable) {
                List<EthernetFrame> sent = from.machine.takeFrames(port(from)).stream()
                        .filter(frame -> loss == 0 || ++frames % loss != 0).toList();
                if (!sent.isEmpty()) {
                    cable.stream().filter(c -> c != from).forEach(c -> c.machine.receiveFrames(port(c), sent));
                }
            }
        }
    }

    private static IoPort port(Console c) { return c.machine.networkPorts().getFirst(); }

    private void await(Console at, String text, int seconds) {
        for (int i = 0; i < seconds * 20 && !at.screen().contains(text); i++) {
            run(1);
        }
        assertTrue(at.screen().contains(text), () -> "\"" + text + "\" did not appear:\n"
                + String.join("\n-----\n", cable.stream().map(Console::screen).toList()));
    }

    /** Types a command on a clean screen, waits for the next prompt and checks what came before it. */
    private void command(Console c, String command, String answer) {
        type(c, "cls\r" + command + "\r");
        for (int i = 0; i < 2400 && !isDone(c); i++) {
            run(1);
        }
        assertTrue(isDone(c), () -> command + " does not end:\n" + c.screen());
        assertTrue(said(c).contains(answer), () -> command + " did not say \"" + answer + "\":\n" + c.screen());
    }

    private static boolean isDone(Console c) {
        String said = said(c);
        return said.substring(said.lastIndexOf('\n') + 1).matches("[A-Z]:\\\\[^ ]*>");
    }

    /** All after the command. */
    private static String said(Console c) {
        String screen = c.screen();
        int line = screen.indexOf('\n');
        return line < 0 ? "" : screen.substring(line + 1).strip();
    }

    private void type(Console c, String text) {
        for (char key : text.toCharArray()) {
            c.type(String.valueOf(key));
            run(1);
        }
    }

    /** An XT that starts from floppies, and a 286 with a floppy of the client in drive B. */
    private Console client(int number, Processor processor, IoPort card, FloppyType type) throws Exception {
        String size = type == FloppyType.F720K ? "_720.img" : ".img";
        Console c = new Console(new Machine(new Machine.Config(processor, processor == Processor.I8086 ? Machine.XT_SPEED : Machine.AT_SPEED, 640,
                VideoCard.CGA, List.of(type, type), List.of(), List.of(card), new byte[128], () -> LocalDateTime.of(1993, 5, 24, 11, 40, 20))));
        c.machine.setNetworkAddress(card, new byte[] {0, 0, 0x1B, 1, 2, (byte) number});
        c.machine.setNetworkCable(card, true);
        MemoryDisk[] disks = {new MemoryDisk(type.geometry(), Files.readAllBytes(Path.of(System.getProperty("freedos.image").replace(".img", size))), false),
                new MemoryDisk(type.geometry(), Files.readAllBytes(Path.of(System.getProperty("software"), "novakdos" + size)), false)};
        floppies.put(c, disks);
        c.machine.insertFloppy(0, disks[0]);
        c.machine.insertFloppy(1, disks[1]);
        c.await("Press any key", 60);
        c.press(ESC);
        c.await("A:\\>", 30);
        c.type("b:\rcls\r");
        c.await("B:\\>", 10);
        return c;
    }

    private final Map<Console, MemoryDisk[]> floppies = new HashMap<>();

    private MemoryDisk floppyOf(Console c, int drive) { return floppies.get(c)[drive]; }

    /** A file at the top of a FAT12 floppy. */
    private static byte[] file(MemoryDisk disk, String name) {
        byte[] d = disk.image();
        int reserved = word(d, 14), size = word(d, 22), top = (reserved + d[16] * size) * 512, data = top + word(d, 17) * 32;
        for (int e = top; e < data; e += 32) {
            if (new String(d, e, 11, StandardCharsets.US_ASCII).equals(name)) {
                byte[] file = new byte[word(d, e + 28) | word(d, e + 30) << 16];
                int per = d[13] * 512;
                for (int at = 0, cluster = word(d, e + 26); at < file.length; at += per) {
                    System.arraycopy(d, data + (cluster - 2) * per, file, at, Math.min(per, file.length - at));
                    int next = word(d, reserved * 512 + cluster * 3 / 2);
                    cluster = cluster % 2 == 0 ? next & 0xFFF : next >> 4;
                }
                return file;
            }
        }
        throw new AssertionError("no " + name);
    }

    private static int word(byte[] d, int at) { return d[at] & 0xFF | (d[at + 1] & 0xFF) << 8; }

    @Test
    void clientsShareDriveF(@TempDir Path folder) throws Exception {
        try (FileDisk first = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("c.img"));
             FileDisk second = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("d.img"))) {
            Console server = install(first, second);
            server.await("File server name:", 20);
            server.type("BIG\r");
            server.await("SUPERVISOR:", 10);
            server.type("boss\r");
            server.await("BIG:", 60);
            Console xt = client(8, Processor.I8086, IoPort.NET_FIRST, FloppyType.F360K);
            Console at = client(9, Processor.I80286, IoPort.NET_FIRST_16, FloppyType.F720K);
            cable.addAll(List.of(server, xt, at));
            type(server, "user add ivan\r");
            await(server, "may be empty:", 5);
            type(server, "Secret1\r");
            await(server, "SYS:USERS\\IVAN", 5);

            type(xt, "novak ivan\r");
            await(xt, "Password:", 60);
            type(xt, "wrong\r");
            await(xt, "Wrong name or password", 20);
            type(xt, "login ivan\r");
            await(xt, "Server BIG", 20);
            run(60);
            type(xt, "secret1\r");
            await(xt, "F:\\SYS\\USERS\\IVAN", 20);
            type(at, "novak\r");
            await(at, "Your name:", 60);
            type(at, "supervisor\r");
            await(at, "Password:", 20);
            type(at, "boss\r");
            await(at, "Your directory is F:\\SYS", 20);

            type(xt, "f:\rcls\r");
            await(xt, "F:\\SYS\\USERS\\IVAN>", 10);
            // A program there and back, once from an 8-bit card and once from a 16-bit one, and it still runs
            command(xt, "copy a:command.com", "command.com");
            command(at, "copy f:\\sys\\users\\ivan\\command.com b:\\back.com", "back.com");
            assertArrayEquals(file(floppyOf(xt, 0), "COMMAND COM"), file(floppyOf(at, 1), "BACK    COM"));
            command(xt, "f:command /c echo started from the server", "started from the server");

            // Everybody sees only what is theirs
            command(xt, "dir", "bytes free");
            assertTrue(xt.screen().contains("COMMAND  COM"), xt.screen());
            command(xt, "dir f:\\", "bytes free");
            assertTrue(xt.screen().contains("SYS") && !xt.screen().contains("VOL1"), xt.screen());
            command(xt, "dir f:\\sys", "bytes free");
            assertTrue(xt.screen().contains("PUBLIC") && !xt.screen().contains("SYSTEM"), xt.screen());
            command(at, "dir f:\\", "bytes free");
            assertTrue(at.screen().contains("VOL1"), at.screen());
            command(xt, "type f:\\sys\\system\\users.txt", "");
            assertTrue(!xt.screen().contains("SUPERVISOR"), xt.screen());
            command(xt, "md f:\\sys\\public\\mine", "");
            command(xt, "echo x> f:\\sys\\public\\mine.txt", "");

            // Directories and small files
            command(xt, "md letters", ">");
            command(xt, "cd letters", "LETTERS>");
            command(xt, "echo first line> a.txt", ">");
            command(xt, "echo second line>> a.txt", ">");
            command(at, "type f:\\sys\\users\\ivan\\letters\\a.txt", "second line");
            assertTrue(at.screen().contains("first line\n"), at.screen());
            command(xt, "ren a.txt b.txt", ">");
            command(xt, "copy b.txt c.txt", "c.txt");
            command(xt, "dir /b", "C.TXT");
            command(xt, "del b.txt", ">");
            command(xt, "del *.txt", ">");
            command(xt, "cd ..", "IVAN>");
            command(xt, "rd letters", ">");
            command(xt, "dir letters", "File not found");
            command(xt, "dir > list", ">");
            command(xt, "type list", "bytes free");

            // The supervisor lends a directory
            command(at, "md f:\\vol1\\games", ">");
            type(server, "grant r ivan vol1:games\r");
            await(server, "VOL1:GAMES", 5);
            command(xt, "dir f:\\", "VOL1");
            command(xt, "echo x> f:\\vol1\\games\\x", ">");
            command(at, "dir f:\\vol1\\games", "File not found");

            command(xt, "b:userlist", "SUPERVISOR");
            command(xt, "b:slist", "BIG");
            type(xt, "cls\rb:setpass\r");
            await(xt, "Old password:", 20);
            type(xt, "secret1\r");
            await(xt, "New password:", 20);
            type(xt, "other\r");
            await(xt, "Once more:", 20);
            type(xt, "other\r");
            await(xt, "password is changed", 20);
            command(xt, "b:logout", "Logged out");
            command(xt, "dir f:", ">");
            type(xt, "cls\rb:login ivan\r");
            await(xt, "Password:", 20);
            type(xt, "other\r");
            await(xt, "Welcome, IVAN", 20);
            command(xt, "b:whoami", "IVAN at server BIG");
            type(server, "cls\rload monitor\r");
            await(server, "Users: 2", 5);

            // The server goes away and comes back
            server.press(ESC);
            type(server, "down\r");
            await(server, "The server is down", 10);
            command(xt, "dir f:", ">");
        }
    }

    @Test
    void nothingIsLostWithABadCableAndASavedWorld(@TempDir Path folder) throws Exception {
        try (FileDisk first = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("c.img"));
             FileDisk second = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("d.img"));
             FileDisk own = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("e.img"))) {
            Console server = install(first, second);
            server.await("File server name:", 20);
            server.type("BIG\r");
            server.await("SUPERVISOR:", 10);
            server.type("\r");
            server.await("BIG:", 60);

            // The client is installed on a hard disk
            Console pc = freeDos(machine(4096, IoPort.NET_FIRST_16, own));
            pc.machine.setNetworkAddress(IoPort.NET_FIRST_16, CLIENT);
            pc.machine.insertFloppy(0, floppy("software", "novakdos_720.img"));
            pc.type("cls\ra:\rinstall\r");
            pc.await("Then type NOVAK", 60);
            pc.machine.insertFloppy(0, null);
            pc.restart();
            pc.await("C:\\>", 90);
            cable.addAll(List.of(server, pc));
            type(pc, "novak supervisor\r");
            await(pc, "Welcome, SUPERVISOR", 60);

            MemoryDisk floppy = new MemoryDisk(FloppyType.F720K.geometry(),
                    Files.readAllBytes(Path.of(System.getProperty("software"), "novakdos_720.img")), false);
            pc.machine.insertFloppy(0, floppy);
            loss = 7;
            type(pc, "cls\rcopy c:\\freedos\\command.com f:\\vol1\\there.com\r");
            run(60);

            // The world is saved while the file is on its way
            for (int i = 0; i < 2; i++) {
                ByteArrayOutputStream saved = new ByteArrayOutputStream();
                cable.get(i).machine.save(saved);
                Console c = new Console(i == 0 ? machine(16384, IoPort.NET_FIRST_16, first, second) : machine(4096, IoPort.NET_FIRST_16, own));
                c.machine.setNetworkAddress(IoPort.NET_FIRST_16, i == 0 ? SERVER : CLIENT);
                if (i == 1) {
                    c.machine.insertFloppy(0, floppy);
                }
                c.machine.load(new ByteArrayInputStream(saved.toByteArray()));
                cable.set(i, c);
            }
            Console again = cable.get(1);
            for (int i = 0; i < 2400 && !isDone(again); i++) {
                run(1);
            }
            command(again, "copy f:\\vol1\\there.com a:back.com", "back.com");
            command(again, "copy c:\\freedos\\command.com a:own.com", "own.com");
            assertArrayEquals(file(floppy, "OWN     COM"), file(floppy, "BACK    COM"));

            // Vikna shows the drive and starts the network by itself
            loss = 0;
            again.machine.insertFloppy(0, new MemoryDisk(FloppyType.F1440K.geometry(),
                    Files.readAllBytes(Path.of(System.getProperty("software"), "vikna3.img")), true));
            type(again, "cls\ra:\rinstall\r");
            await(again, "Vikna is installed", 90);
            again.machine.insertFloppy(0, null);
            again.restart();
            await(again, "C:\\>", 90);
            type(again, "vikna\r");
            run(200);
            again.press(END);
            run(20);
            again.press(ENTER);
            await(again, "Your name:", 60);
            type(again, "supervisor\r");
            run(300);
            VgaTest.shot(again.machine.frame(), "novak_vikna");
            for (int key : new int[] {HOME, RIGHT, RIGHT, ENTER}) {
                again.press(key);
                run(100);
            }
            VgaTest.shot(again.machine.frame(), "novak_vikna_drive");
            again.restart();
            await(again, "C:\\>", 90);
            type(again, "novak supervisor\r");
            await(again, "Welcome, SUPERVISOR", 60);

            // Many files, more than one answer holds
            command(again, "md f:\\vol1\\many", ">");
            command(again, "for %a in (1 2 3 4 5 6 7 8) do @for %b in (1 2 3 4 5 6 7 8) do @echo %a%b> f:\\vol1\\many\\file%a%b", ">");
            command(again, "dir f:\\vol1\\many", "64 file(s)");
            command(again, "xcopy f:\\vol1\\many c:\\many /i", "64 file(s) copied");
            command(again, "type c:\\many\\file78", "78");
            command(again, "del f:\\vol1\\many\\file?7", ">");
            command(again, "dir f:\\vol1\\many", "56 file(s)");
        }
    }
}
