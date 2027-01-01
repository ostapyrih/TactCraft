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
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Novak NetWork: the kernel on a server that FreeDOS was installed on. */
class NovakTest {
    private static final byte[] SERVER = {0, 0, 0x1B, 1, 2, 3}, CLIENT = {0, 0, 0x1B, 1, 2, 9};
    private static final int ALT = 0x38, ESC = 0x01, ENTER = 0x1C, HOME = 0x47, END = 0x4F, RIGHT = 0x4D, LEFT = 0x4B;

    private static Machine machine(int memory, IoPort card, Disk... disks) { return machine(memory, List.of(card), disks); }

    private static Machine machine(int memory, List<IoPort> cards, Disk... disks) {
        IoPort card = cards.getFirst();
        Machine m = new Machine(new Machine.Config(Processor.I80386, Machine.SPEED_386, memory, VideoCard.VGA, List.of(FloppyType.F1440K),
                List.of(disks), cards, new byte[128], () -> LocalDateTime.of(1993, 5, 24, 10, 30, 15)));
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
    private static Console install(Disk first, Disk second, IoPort... more) throws Exception {
        List<IoPort> cards = new ArrayList<>(List.of(IoPort.NET_FIRST_16));
        cards.addAll(List.of(more));
        Console c = freeDos(machine(16384, cards, first, second));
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

    /** The server gives out addresses and names, also through a router. */
    @Test
    void givesAddressesAndNames(@TempDir Path folder) throws Exception {
        try (FileDisk first = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("c.img"));
             FileDisk second = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("d.img"))) {
            Console server = install(first, second);
            server.await("File server name:", 20);
            server.type("Office\r");
            server.await("SUPERVISOR:", 10);
            server.type("\r");
            server.await("OFFICE:", 40);
            List<Console> all = IntStream.rangeClosed(4, 7).parallel().mapToObj(NovakTest::withNetworkFloppy).toList();
            Console a = all.get(0), b = all.get(1), router = all.get(2), far = all.get(3);
            cable.addAll(List.of(server, a, b, router));
            beyond.addAll(List.of(router, far));

            type(a, "net\r");
            await(a, "No server gives out addresses here", 60);
            // Somebody took number 20 by himself
            type(b, "net 20\rwebsrv b:\\\r");
            await(b, "MOZAIKA 192.168.1.20", 60);
            type(server, "cls\rload tcpip addr=10\rload dns\rload dhcp from=20 to=30\rhost add shop 5\rhost add farm.far 2.7\r");
            await(server, "from number 20 to 30", 10);
            await(server, "FARM.FAR", 10);
            type(a, "cls\rnet auto\r");
            await(a, "IPADDR 192.168.1.21", 60);
            await(a, "NAMESERVER 192.168.1.10", 10);
            await(a, "PASSWORD", 10);
            type(server, "cls\rleases\r");
            await(server, "in use by somebody", 10);
            await(server, "192.168.1.21  00:00:1B:01:02:04", 10);

            command(a, "net test office", "Everything works");
            assertTrue(a.screen().contains("192.168.1.10"), a.screen());
            command(a, "net test nobody", "No computer has this name");
            command(a, "net test shop", "Nobody has this address here");
            b.press(ESC);
            run(20);
            type(b, "cls\rnet 22\r");
            await(b, "PASSWORD", 30);
            type(server, "cls\rleases\r");
            await(server, "192.168.1.22  00:00:1B:01:02:05", 10);
            type(b, "cls\rnet 5 dns 10\rwebsrv b:\\\r");
            await(b, "MOZAIKA 192.168.1.5", 60);
            type(a, "cls\rmozaika Shop/index.htm\r");
            await(a, "What I sell", 60);
            loss = 4;
            a.press(ESC);
            run(20);
            command(a, "net test shop", "Everything works");
            loss = 0;

            // The other side of a router asks the same server
            type(router, "route 1.9 2.1\r");
            await(router, "This computer is a router now", 60);
            type(far, "net auto\r");
            await(far, "IPADDR 192.168.2.20", 60);
            await(far, "GATEWAY 192.168.2.1", 10);
            await(far, "PASSWORD", 10);
            command(far, "net test shop", "Everything works");
            type(far, "cls\rmozaika shop\r");
            await(far, "What I sell", 60);

            // Both the server and its clients remember
            type(server, "down\rexit\r");
            await(server, "C:\\>", 120);
            type(server, "cls\rtype c:\\novak\\sys\\system\\leases.txt\r");
            await(server, "192.168.2.20  00:00:1B:01:02:07", 20);
            type(server, "cls\rserver\r");
            await(server, "OFFICE:", 60);
            type(server, "cls\rload tcpip addr=10\rload dns\rload dhcp from=20 to=30\r");
            await(server, "from number 20 to 30", 10);
            type(a, "cls\rnet\r");
            await(a, "IPADDR 192.168.1.21", 60);
            await(a, "PASSWORD", 10);
            type(server, "cls\rhost\r");
            await(server, "SHOP                 192.168.1.5", 10);
        }
    }

    /** Number 6 has two cards. */
    private static Console withNetworkFloppy(int number) {
        try {
            List<IoPort> cards = number == 6 ? List.of(IoPort.NET_FIRST, IoPort.NET_SECOND) : List.of(IoPort.NET_FIRST);
            Console c = new Console(new Machine(new Machine.Config(Processor.I8086, Machine.XT_SPEED, 640, VideoCard.CGA,
                    List.of(FloppyType.F720K, FloppyType.F360K), List.of(), cards, new byte[128], () -> LocalDateTime.of(1993, 5, 24, 10, 30, 15))));
            for (IoPort card : cards) {
                c.machine.setNetworkAddress(card, new byte[] {0, 0, 0x1B, 1, card == IoPort.NET_SECOND ? (byte) 9 : 2, (byte) number});
                c.machine.setNetworkCable(card, true);
            }
            c.machine.insertFloppy(0, floppy("freedos.image", null));
            c.machine.insertFloppy(1, new MemoryDisk(FloppyType.F360K.geometry(), Files.readAllBytes(Path.of(System.getProperty("software"), "net.img")), false));
            c.await("Press any key", 60);
            c.press(1);
            c.await("A:\\>", 30);
            c.type("b:\rcls\r");
            c.run(20);
            return c;
        } catch (Exception e) {
            throw new IllegalStateException(e);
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

    /** Starts the server on disks that have it already. */
    private static Console restarted(Disk... disks) throws Exception {
        Console c = new Console(machine(8192, IoPort.NET_FIRST_16, disks));
        c.await("C:\\>", 90);
        c.type("cls\rserver\r");
        c.await("TWIN:", 60);
        return c;
    }

    /** One of two disks may get lost. */
    /** Everything goes onto a cassette, and from there to the disk of another server. The console is on a terminal, too. */
    @Test
    void savesToTape(@TempDir Path folder) throws Exception {
        try (FileDisk first = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("c.img"));
             FileDisk second = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("d.img"));
             FileDisk other = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("e.img"));
             FileDisk more = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("f.img"));
             FileDisk tape = new FileDisk(DiskGeometry.TAPE_150MB, folder.resolve("t.img"))) {
            Console c = install(first, second, IoPort.TAPE, IoPort.COM1);
            c.await("File server name:", 20);
            c.type("Safe\r");
            c.await("SUPERVISOR:", 10);
            c.type("key\r");
            c.await("SAFE:", 40);
            c.type("cls\ruser add ivan\rsecret\rtape\r");
            c.await("no cassette", 20);
            c.machine.insertTape(tape);
            c.type("cls\rtape\r");
            c.await("no backup on this cassette", 10);
            c.type("cls\rbackup sys\r");
            c.await("goes on", 10);
            c.type("volumes\r");
            c.await("VOL1", 5);
            c.await("Backup of SYS is complete", 200);

            c.machine.takeSerial(IoPort.COM1);
            c.machine.receiveSerial(IoPort.COM1, List.of(SerialEvent.lines(0, SerialEvent.CTS | SerialEvent.DSR)));
            c.type("cls\rconsole com1\r");
            StringBuilder there = new StringBuilder();
            heard(c, there, 20);
            c.machine.receiveSerial(IoPort.COM1, "help\r".chars().mapToObj(b -> SerialEvent.data(0, b, 12, SerialEvent.FORMAT_8N1)).toList());
            heard(c, there, 100);
            assertTrue(there.toString().contains("also at COM1 now") && there.toString().contains("SAFE:\033[0mhelp\r\n")
                    && there.toString().contains("runs at each start.\r\n") && there.toString().contains("VOLUMES"), there.toString());
            c.await("runs at each start", 1);

            c.machine.insertTape(null);
            Console fresh = install(other, more, IoPort.TAPE);
            fresh.await("File server name:", 20);
            fresh.type("Fresh\r");
            fresh.await("SUPERVISOR:", 10);
            fresh.type("\r");
            fresh.await("FRESH:", 40);
            fresh.machine.insertTape(tape);
            fresh.type("cls\ruser add late\r\rrestore sys\r");
            fresh.await("Volume SYS of server SAFE, 1993-05-24", 20);
            fresh.type("YES\r");
            fresh.await("Restore of SYS is complete", 200);
            fresh.type("cls\ruser\r");
            fresh.await("IVAN", 10);
            fresh.await("LATE", 1);
            fresh.type("cls\rrestore sys:users\\nobody\r");
            fresh.await("Type YES", 20);
            fresh.type("YES\r");
            fresh.await("Restore stopped", 200);
        }
    }

    private static void heard(Console c, StringBuilder to, int ticks) throws Exception {
        for (int i = 0; i < ticks; i++) {
            c.run(1);
            for (SerialEvent event : c.machine.takeSerial(IoPort.COM1)) {
                if (event.kind() == SerialEvent.Kind.DATA) {
                    assertEquals(12, event.divisor());
                    to.append((char) event.value());
                }
            }
        }
    }

    @Test
    void mirrorsADisk(@TempDir Path folder) throws Exception {
        try (FileDisk first = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("c.img"));
             FileDisk second = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("d.img"))) {
            Console c = install(first, second);
            c.await("File server name:", 20);
            c.type("Twin\r");
            c.await("Password for the user SUPERVISOR:", 10);
            c.type("\r");
            c.await("TWIN:", 40);
            c.type("cls\rmirror start\r");
            c.await("Type YES", 10);
            c.type("no\rvolumes\r");
            c.await("VOL1", 10);
            c.type("cls\rmirror start\r");
            c.await("Type YES", 10);
            c.type("YES\r");
            c.await("goes on working", 10);
            c.type("cls\rvolumes\ruser add early\r\r");  // while it copies
            c.await("USERS\\EARLY", 20);
            assertTrue(!c.screen().contains("VOL1"), c.screen());
            c.await("Disk 2 is the same as disk 1 now", 300);
            c.type("cls\ruser add late\r\r");
            c.await("USERS\\LATE", 20);
            c.type("cls\rmirror\rmount vol1\r");
            c.await("All is on both", 10);
            c.await("there is no VOL1", 10);

            // The power fails and disk 1 is gone. Disk 2 starts DOS and the server, and knows everything.
            c = restarted(second);
            c.await("The mirror is missing", 5);
            c.type("cls\ruser\r");
            c.await("EARLY", 10);
            c.await("LATE", 10);
            c.type("user add alone\r\r");
            c.await("USERS\\ALONE", 20);
            c.type("cls\rdown\r");
            c.await("The server is down", 10);

            // The old disk comes back, first into the wrong place
            c = restarted(first, second);
            c.await("Disk 2 is newer than disk 1", 5);
            c.type("cls\ruser\rmirror\r");
            c.await("The mirror does not work", 10);
            assertTrue(!c.screen().contains("ALONE"), c.screen());
            c = restarted(second, first);
            c.await("Disk 2 is the mirror of disk 1", 5);
            c.await("Disk 2 is the same as disk 1 now", 300);
            c.type("down\r");
            c.await("The server is down", 10);
            c = restarted(first);
            c.type("cls\ruser\r");
            c.await("ALONE", 10);
        }
    }

    private final List<Console> cable = new ArrayList<>();
    private final List<Console> beyond = new ArrayList<>();  // behind the second card of a router

    private Runnable radio = () -> { };
    private int loss;       // one frame in so many does not arrive
    private int frames;

    private void run(int ticks) {
        for (int i = 0; i < ticks; i++) {
            Stream.concat(cable.stream(), beyond.stream()).distinct().forEach(c -> c.run(1));
            exchange(cable, NovakTest::port);
            exchange(beyond, c -> c.machine.networkPorts().getLast());
            radio.run();
        }
    }

    private void exchange(List<Console> on, Function<Console, IoPort> port) {
        for (Console from : on) {
            List<EthernetFrame> sent = from.machine.takeFrames(port.apply(from)).stream()
                    .filter(frame -> loss == 0 || ++frames % loss != 0).toList();
            if (!sent.isEmpty()) {
                on.stream().filter(c -> c != from).forEach(c -> c.machine.receiveFrames(port.apply(c), sent));
            }
        }
    }

    private static IoPort port(Console c) { return c.machine.networkPorts().getFirst(); }

    private void await(Console at, String text, int seconds) {
        for (int i = 0; i < seconds * 20 && !at.screen().contains(text); i++) {
            run(1);
        }
        assertTrue(at.screen().contains(text), () -> "\"" + text + "\" did not appear:\n"
                + String.join("\n-----\n", Stream.concat(cable.stream(), beyond.stream()).distinct().map(Console::screen).toList()));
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
        Console c = started(processor, List.of(card), type, "novakdos");
        c.machine.setNetworkAddress(card, new byte[] {0, 0, 0x1B, 1, 2, (byte) number});
        c.machine.setNetworkCable(card, true);
        return c;
    }

    private Console started(Processor processor, List<IoPort> cards, FloppyType type, String software) throws Exception {
        String size = type == FloppyType.F720K ? "_720.img" : ".img";
        Console c = new Console(new Machine(new Machine.Config(processor, processor == Processor.I8086 ? Machine.XT_SPEED : Machine.AT_SPEED, 640,
                VideoCard.CGA, List.of(type, type), List.of(), cards, new byte[128], () -> LocalDateTime.of(1993, 5, 24, 11, 40, 20))));
        MemoryDisk[] disks = {new MemoryDisk(type.geometry(), Files.readAllBytes(Path.of(System.getProperty("freedos.image").replace(".img", size))), false),
                new MemoryDisk(type.geometry(), Files.readAllBytes(Path.of(System.getProperty("software"), software + size)), false)};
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

    /** A palmtop has no room for a card, only a radio modem at COM1. */
    @Test
    void driveFWorksByRadio(@TempDir Path folder) throws Exception {
        try (FileDisk first = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("c.img"));
             FileDisk second = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("d.img"))) {
            Console server = install(first, second);
            server.await("File server name:", 20);
            server.type("BIG\r");
            server.await("SUPERVISOR:", 10);
            server.type("boss\r");
            server.await("BIG:", 60);
            Console gate = started(Processor.I8086, List.of(IoPort.NET_FIRST, IoPort.COM1), FloppyType.F360K, "net");
            gate.machine.setNetworkAddress(IoPort.NET_FIRST, new byte[] {0, 0, 0x1B, 1, 2, 8});
            gate.machine.setNetworkCable(IoPort.NET_FIRST, true);
            // Its own drives go up to F:, the floppies of another computer
            Path image = folder.resolve("palmtop.img");
            Files.copy(Path.of(System.getProperty("freedos.image")).resolveSibling("palmtop.img"), image);
            Console palmtop = new Console(new Machine(new Machine.Config(Machine.XT_SPEED, 640, VideoCard.CGA, List.of(FloppyType.F720K),
                    List.of(new FileDisk(DiskGeometry.PALMTOP_2MB, image)), List.of(IoPort.COM1), new byte[128], () -> LocalDateTime.of(1993, 5, 24, 11, 40, 20))));
            palmtop.await("C:\\>", 90);
            MemoryDisk floppy = new MemoryDisk(FloppyType.F720K.geometry(),
                    Files.readAllBytes(Path.of(System.getProperty("software"), "novakdos_720.img")), false);
            palmtop.machine.insertFloppy(0, floppy);
            palmtop.type("cls\ra:\rinstall\r");
            palmtop.await("Then type NOVAK", 60);
            palmtop.restart();
            palmtop.await("C:\\>", 90);
            cable.addAll(List.of(server, gate));
            Runnable modems = NetworkTest.radio(9600, gate, palmtop);
            radio = () -> {
                palmtop.run(1);
                modems.run();
            };
            type(gate, "net 5\r");
            await(gate, "PASSWORD", 60);
            type(gate, "cls\rgate\r");
            await(gate, "Frames sent", 20);
            type(palmtop, "novak supervisor\r");
            await(palmtop, "Password:", 90);
            type(palmtop, "boss\r");
            await(palmtop, "Your directory is G:\\SYS", 60);
            run(200);
            command(palmtop, "echo by radio> g:\\sys\\public\\a.txt", ">");
            command(palmtop, "type g:\\sys\\public\\a.txt", "by radio");
            command(palmtop, "copy a:nvx.com g:\\sys\\public", "nvx.com");
            command(palmtop, "copy g:\\sys\\public\\nvx.com a:back.com", "back.com");
            assertArrayEquals(file(floppy, "NVX     COM"), file(floppy, "BACK    COM"));
        }
    }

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

    /** What the printer got until now, with every key of the buffer taken out of it. */
    private String printed(PrinterLink printer, StringBuilder paper) {
        for (int c = printer.poll(); c >= 0; c = printer.poll()) {
            paper.append((char) c);
        }
        return paper.toString();
    }

    @Test
    void usersWriteLettersTalkAndPrint(@TempDir Path folder) throws Exception {
        try (FileDisk first = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("c.img"));
             FileDisk second = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("d.img"))) {
            Console server = install(first, second, IoPort.LPT_FIRST);
            PrinterLink printer = new PrinterLink();
            StringBuilder paper = new StringBuilder();
            server.machine.connect(IoPort.LPT_FIRST, printer);
            server.await("File server name:", 20);
            server.type("BIG\r");
            server.await("SUPERVISOR:", 10);
            server.type("\r");
            server.await("BIG:", 60);
            Console xt = client(8, Processor.I8086, IoPort.NET_FIRST, FloppyType.F360K);
            Console at = client(9, Processor.I80286, IoPort.NET_FIRST_16, FloppyType.F720K);
            cable.addAll(List.of(server, xt, at));
            for (String name : List.of("ivan", "olena")) {
                type(server, "user add " + name + "\r");
                await(server, "may be empty:", 5);
                type(server, "\r");
                await(server, "SYS:USERS\\" + name.toUpperCase(), 5);
            }
            type(xt, "novak ivan\r");
            await(xt, "Welcome, IVAN", 60);
            type(at, "novak olena\r");
            await(at, "Welcome, OLENA", 60);

            // A letter, typed, and one that is a file
            command(xt, "mail nobody a.txt", "There is no user NOBODY");
            type(xt, "cls\rmail\r");
            await(xt, "There are no letters", 20);
            type(xt, "w");
            await(xt, "To:", 5);
            type(xt, "olena\r");
            await(xt, "Subject:", 20);
            type(xt, "Iron\r");
            await(xt, "only a dot", 5);
            run(20);
            type(xt, "I have 64 iron.\rDo you need it?\r.\r");
            await(xt, "in the box of OLENA", 20);
            type(xt, " ");
            await(xt, "There are no letters", 20);
            xt.press(ESC);
            await(xt, "B:\\>", 20);
            command(xt, "mail olena b:\\readme.txt", "in the box of OLENA");
            command(at, "dir f:\\sys\\mail\\ivan", ">");
            assertTrue(!at.screen().contains("bytes free") || at.screen().contains("File not found"), at.screen());
            command(xt, "type f:\\sys\\mail\\olena\\00000001.msg", ">");
            assertTrue(!xt.screen().contains("iron"), xt.screen());

            type(at, "cls\rlogin olena\r");
            await(at, "New letters: 2", 20);
            type(at, "cls\rmail\r");
            await(at, "Letters: 2, new: 2", 20);
            assertTrue(at.screen().contains("2 * IVAN") && at.screen().contains("Iron"), at.screen());
            type(at, "2");
            await(at, "Do you need it?", 20);
            assertTrue(at.screen().contains("From:    IVAN\n"), at.screen());
            type(at, "a");
            await(at, "Re: Iron", 20);
            run(20);
            type(at, "Yes!\r.\r");
            await(at, "in the box of IVAN", 20);
            type(at, "  ");
            await(at, "Letters: 2, new: 1", 20);
            type(at, "1");
            await(at, "-- more --", 20);
            type(at, "d");
            await(at, "Letters: 1, new: 0", 20);
            at.press(ESC);
            await(at, "B:\\>", 20);

            // Vikna shows the same in windows, see below; now they talk
            type(xt, "cls\rtalk\r");
            await(xt, "* IVAN is here", 20);
            type(at, "cls\rtalk\r");
            await(at, "* OLENA is here", 20);
            await(xt, "* OLENA is here", 20);
            type(xt, "half a sen");
            type(at, "hello\r");
            await(xt, "OLENA: hello", 20);
            assertTrue(xt.screen().contains("> half a sen"), xt.screen());
            type(xt, "tence\r");
            await(at, "IVAN: half a sentence", 20);
            type(at, "/who\r");
            await(at, "Logged in: IVAN  OLENA", 20);
            type(at, "/room games\r");
            await(at, "Room GAMES", 20);
            await(xt, "* OLENA has left", 20);
            type(at, "secret\r");
            await(at, "OLENA: secret", 20);
            run(60);
            assertTrue(!xt.screen().contains("secret"), xt.screen());
            at.press(ESC);
            xt.press(ESC);
            await(at, "B:\\>", 20);
            await(xt, "B:\\>", 20);

            // Nobody of them has a printer, and that of the server is off at first
            command(xt, "capture", "printer of the server now");
            command(at, "capture", "printer of the server now");
            command(xt, "echo one from Ivan> prn", ">");
            command(at, "copy install.bat lpt1", ">");
            run(140);
            command(at, "queue", "switched off");
            assertTrue(at.screen().contains("IVAN") && at.screen().contains("OLENA"), at.screen());
            command(at, "queue 1", "not yours");
            type(server, "cls\rqueue\r");
            await(server, "waiting", 5);
            assertEquals("", printed(printer, paper));
            printer.set(true, true);
            run(100);
            assertTrue(printed(printer, paper).startsWith("one from Ivan\r\n"), paper.toString());
            for (int i = 0; i < 100; i++) {
                run(2);
                printed(printer, paper);
            }
            String batch = new String(file(floppyOf(at, 1), "INSTALL BAT"), StandardCharsets.US_ASCII);
            assertEquals("one from Ivan\r\n" + batch, printed(printer, paper));
            command(at, "queue", "ready");
            command(xt, "capture off", "your own again");

            // No paper. The server is switched off meanwhile and prints it afterwards
            printer.set(true, false);
            command(at, "echo later> prn", ">");
            run(140);
            command(at, "queue", "no paper");
            type(server, "cls\rdown\r");
            await(server, "The server is down", 10);
            type(server, "exit\r");
            run(100);
            await(server, "C:\\>", 90);
            paper.setLength(0);
            printer.set(true, true);
            type(server, "cls\rserver\r");
            await(server, "BIG:", 60);
            run(60);
            assertEquals("later\r\n", printed(printer, paper));
        }
    }

    /** Pages of the server and of a user, a guest book, and the file service at the same time. */
    @Test
    void showsPagesAndKeepsAGuestBook(@TempDir Path folder) throws Exception {
        try (FileDisk first = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("c.img"));
             FileDisk second = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("d.img"))) {
            Console server = install(first, second);
            server.await("File server name:", 20);
            server.type("BIG\r");
            server.await("SUPERVISOR:", 10);
            server.type("\r");
            server.await("BIG:", 60);
            Console xt = client(8, Processor.I8086, IoPort.NET_FIRST, FloppyType.F360K);
            cable.addAll(List.of(server, xt));
            type(server, "user add ivan\r\r");
            await(server, "SYS:USERS\\IVAN", 5);
            type(server, "cls\rload tcpip addr=192.168.1.10\r");
            await(server, "address is 192.168.1.10", 5);
            type(server, "load httpd\r");
            await(server, "MOZAIKA 192.168.1.10", 5);
            type(server, "cls\rstartup add load tcpip addr=192.168.1.10\rstartup add LOAD HTTPD\r");
            await(server, "5  LOAD HTTPD", 5);
            type(server, "cls\rstartup delete 5\r");
            await(server, "4  load tcpip", 5);
            type(server, "startup add load httpd\r");
            await(server, "5  load httpd", 5);

            type(xt, "novak ivan\r");
            await(xt, "Welcome, IVAN", 60);
            command(xt, "md f:\\sys\\users\\ivan\\web", ">");
            command(xt, "echo Ivan sells ^<iron^>. >f:\\sys\\users\\ivan\\web\\index.htm", ">");
            command(xt, "copy nvx.asm f:\\sys\\users\\ivan\\web\\long.txt", ">");
            command(xt, "copy b:login.com f:\\sys\\users\\ivan\\web\\_mine.txt", ">");
            xt.machine.insertFloppy(1, new MemoryDisk(FloppyType.F360K.geometry(), Files.readAllBytes(Path.of(System.getProperty("software"), "net.img")), false));
            run(20);
            type(xt, "cls\rnet 8\r");  // the packet driver is there already
            await(xt, "running already", 60);
            await(xt, "FTPSRV_PASSWORD", 60);
            command(xt, "ping 192.168.1.10", "Replies received: 4");

            type(xt, "cls\rmozaika 192.168.1.10\r");
            await(xt, "Welcome to our server", 60);
            loss = 9;
            xt.press(0x1C);
            await(xt, "Your name:", 60);
            type(xt, "Ivan & Olena\t<b>Hi</b> 100%\t");
            await(xt, "<b>Hi</b> 100%_", 20);
            xt.press(0x1C);
            await(xt, "24.05.1993", 90);
            assertTrue(xt.screen().contains("Ivan & Olena, 24.05.1993") && xt.screen().replaceAll("_", "").contains("      <b>Hi</b> 100%"), xt.screen());
            type(xt, "Nobody\t\t");
            xt.press(0x1C);
            await(xt, "fill in: TEXT", 90);
            type(xt, "g192.168.1.10/~ivan\r");
            await(xt, "Ivan sells .", 60);
            type(xt, "g192.168.1.10/~ivan/long.txt\r");
            await(xt, "NVX", 90);
            xt.press(END);
            run(20);
            assertTrue(xt.screen().contains("stack") || xt.screen().contains("res"), xt.screen());
            for (String path : new String[] {"~ivan/_mine.txt", "guest.frm", "..%2fsystem/server.log", "%2e%2e/system/server.log", "~everyone/", "~ivan/../../mail/"}) {
                type(xt, "g192.168.1.10/" + path + "\r");
                run(40);
                await(xt, "There is no such page", 60);
                xt.press(0x0E);
                run(40);
                await(xt, "Mozaika - http://192.168.1.10/~ivan/long.txt", 60);
            }
            xt.press(ESC);
            await(xt, "B:\\>", 20);
            command(xt, "dir f:\\", "bytes free");
            loss = 0;

            // Idle again it costs next to nothing
            run(300);
            long before = server.executed;
            run(200);
            assertTrue((server.executed - before) / 200 < Machine.SPEED_386 / 20 / 50, "idle takes " + (server.executed - before) / 200);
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
            type(again, "cls\ra:\rinstall manual\r");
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
            // Mail and Talk have windows there
            again.press(ESC);
            run(40);
            again.press(END);
            again.press(LEFT);
            again.press(LEFT);
            run(20);
            VgaTest.shot(again.machine.frame(), "novak_vikna_icons");
            again.press(ENTER);
            run(100);
            VgaTest.shot(again.machine.frame(), "novak_vikna_mail");
            for (String text : new String[] {"w", "guest\r", "Hello\r", "Vikna wrote this.\r", ".\r"}) {
                for (char key : text.toCharArray()) {  // a window draws itself anew for each
                    type(again, String.valueOf(key));
                    run(5);
                }
                run(40);
            }
            VgaTest.shot(again.machine.frame(), "novak_vikna_letter");
            type(again, " ");
            run(60);
            again.press(ESC);
            run(100);
            again.press(END);
            run(10);
            again.press(LEFT);
            run(10);
            again.press(ENTER);
            run(100);
            for (char key : "Is anybody here?\r/who\r".toCharArray()) {
                type(again, String.valueOf(key));
                run(5);
            }
            run(60);
            VgaTest.shot(again.machine.frame(), "novak_vikna_talk");
            again.press(ESC);
            run(100);
            again.restart();
            await(again, "C:\\>", 90);
            type(again, "novak supervisor\r");
            await(again, "Welcome, SUPERVISOR", 60);

            command(again, "type f:\\sys\\mail\\guest\\00000001.msg", "Vikna wrote this.");

            // The pages of the server in a window
            type(cable.get(0), "cls\rload tcpip addr=192.168.1.10\rload httpd\r");
            await(cable.get(0), "MOZAIKA 192.168.1.10", 5);
            again.machine.insertFloppy(0, new MemoryDisk(FloppyType.F720K.geometry(),
                    Files.readAllBytes(Path.of(System.getProperty("software"), "net_720.img")), true));
            type(again, "cls\ra:\rinstall\r");
            await(again, "Ready", 90);
            run(40);  // it still reads the end of INSTALL.BAT
            again.machine.insertFloppy(0, null);
            type(again, "c:\rcls\rnet 4\r");
            await(again, "running already", 60);
            type(again, "vikna\r");
            run(200);
            VgaTest.shot(again.machine.frame(), "novak_vikna_web_icons");
            for (int key : new int[] {END, LEFT, LEFT, ENTER}) {
                again.press(key);
                run(30);
            }
            run(100);
            VgaTest.shot(again.machine.frame(), "mozaika_about");
            again.press(0x3C);
            run(40);
            for (char key : "192.168.1.10\r".toCharArray()) {
                type(again, String.valueOf(key));
                run(5);
            }
            run(100);
            VgaTest.shot(again.machine.frame(), "mozaika_page");
            again.press(ENTER);
            run(100);
            for (char key : "Olena\tWho sells iron?\t".toCharArray()) {
                type(again, String.valueOf(key));
                run(5);
            }
            again.press(ENTER);
            run(150);
            VgaTest.shot(again.machine.frame(), "mozaika_guest");
            again.press(ESC);
            run(100);
            again.restart();
            await(again, "C:\\>", 90);
            type(again, "novak supervisor\r");
            await(again, "Welcome, SUPERVISOR", 60);
            command(again, "type f:\\sys\\web\\guest.htm", "Who sells iron?");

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
