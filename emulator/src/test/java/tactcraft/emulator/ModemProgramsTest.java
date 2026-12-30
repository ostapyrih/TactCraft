package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tactcraft.telephone.Modem;
import tactcraft.telephone.Tone;

/** COMM on one computer calls BBS on another one. The line between the modems is reduced to what they notice of it. */
class ModemProgramsTest {
    private final Console[] computers = new Console[2];
    private final Modem[] modems = {new Modem(), new Modem()};
    private final byte[][] floppies = new byte[2][];
    private Console caller, board;
    private String dialled = "";

    private static byte[] read(String name) throws Exception {
        return Files.readAllBytes(Path.of(System.getProperty("software"), name));
    }

    @BeforeEach
    void boot() throws Exception {
        byte[] freedos = Files.readAllBytes(Path.of(System.getProperty("freedos.image")));
        String[] images = {"comm.img", "bbs.img"};
        for (int i = 0; i < 2; i++) {
            floppies[i] = read(images[i]);
            Console c = new Console(new Machine(new Machine.Config(Machine.XT_SPEED, 640, VideoCard.CGA,
                    List.of(FloppyType.F360K, FloppyType.F360K), List.of(), List.of(IoPort.COM1), new byte[128],
                    () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
            c.machine.insertFloppy(0, new MemoryDisk(FloppyType.F360K.geometry(), freedos, true));
            c.machine.insertFloppy(1, new MemoryDisk(FloppyType.F360K.geometry(), floppies[i], false));
            c.await("Press any key", 60);
            c.press(0x01);
            c.await("A:\\>", 30);
            c.type("b:\rcls\r");
            computers[i] = c;
        }
        caller = computers[0];
        board = computers[1];
    }

    /** A second caller and a BBS with a card for four modems. The exchange has two numbers for the BBS. */
    @Test
    void severalLines() throws Exception {
        Console[] cs = new Console[3];
        Modem[] ms = {new Modem(), new Modem(), new Modem(), new Modem()};
        List<List<IoPort>> ports = List.of(List.of(IoPort.COM1), List.of(IoPort.COM1), List.of(IoPort.COM1, IoPort.COM5, IoPort.COM6, IoPort.COM7, IoPort.COM8));
        byte[] freedos = Files.readAllBytes(Path.of(System.getProperty("freedos.image")));
        byte[] shared = read("bbs.img");
        for (int i = 0; i < 3; i++) {
            Console c = cs[i] = new Console(new Machine(new Machine.Config(Machine.XT_SPEED, 640, VideoCard.CGA,
                    List.of(FloppyType.F360K, FloppyType.F360K), List.of(), ports.get(i), new byte[128],
                    () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
            c.machine.insertFloppy(0, new MemoryDisk(FloppyType.F360K.geometry(), freedos, true));
            c.machine.insertFloppy(1, new MemoryDisk(FloppyType.F360K.geometry(), i == 2 ? shared : read("comm.img"), false));
            c.await("Press any key", 60);
            c.press(0x01);
            c.await("A:\\>", 30);
            c.type("b:\rcls\r");
        }
        String[] dialled = {"", "", "", ""};
        // Modem 0 and 1 are at the callers, 2 at COM5 and 3 at COM8. COM6 has none.
        Runnable step = () -> {
            for (int m = 0; m < 4; m++) {
                Machine machine = cs[Math.min(m, 2)].machine;
                IoPort port = m < 2 ? IoPort.COM1 : m == 2 ? IoPort.COM5 : IoPort.COM8;
                if (m < 3) {
                    cs[m].run(1);
                }
                Modem modem = ms[m], other = ms[(m + 2) % 4];
                if (m < 2 && !modem.isOffHook()) {
                    dialled[m] = "";
                }
                boolean calling = dialled[m % 2].equals("102") && ms[m % 2].isOffHook(), through = calling && ms[m % 2 + 2].isOffHook();
                modem.tick(m >= 2 && calling && !through, m >= 2 || through ? Tone.OFF : calling ? Tone.RINGING : Tone.DIAL, through ? other : null);
                char key = modem.takeDialled();
                dialled[m] += key == 0 ? "" : key;
                var sent = new java.io.ByteArrayOutputStream();
                for (SerialEvent event : machine.takeSerial(port)) {
                    if (event.kind() == SerialEvent.Kind.DATA) {
                        sent.write(event.value());
                    } else if (event.kind() == SerialEvent.Kind.LINES) {
                        modem.dataTerminalReady((event.value() & SerialEvent.DSR) != 0);
                    }
                }
                modem.receive(sent.toByteArray());
                List<SerialEvent> answer = new ArrayList<>();
                answer.add(SerialEvent.lines(0, SerialEvent.DSR | (modem.isReady() ? SerialEvent.CTS : 0) | (modem.hasCarrier() ? SerialEvent.DCD : 0)));
                for (byte b : modem.takeOutput()) {
                    answer.add(SerialEvent.data(0, b & 0xFF, 12, SerialEvent.FORMAT_8N1));
                }
                machine.receiveSerial(port, answer);
            }
        };
        Lines l = new Lines(cs, step);
        l.type(2, "bbs 5 5\r");
        l.see(2, "BBS 1 5 6 7", 20);
        l.type(2, "cls\r");
        l.type(2, "bbs 5 6 8\r");
        l.see(2, "BBS 1.1 waits for a call", 40);
        for (int i = 0; i < 2; i++) {
            l.type(i, "comm\r");
            l.see(i, "OK", 20);
            l.type(i, "atdt102\r");
            l.see(i, "Your name:", 60);
            l.type(i, (i == 0 ? "ira" : "petro") + "\r");
            l.see(i, "Join (Y/N)?", 10);
            l.type(i, "y");
            l.see(i, "real one here:", 10);
            l.type(i, "x\r");
            l.see(i, "Once more:", 10);
            l.type(i, "x\r");
            l.see(i, "G goodbye\n>", 20);
        }
        assertFalse(cs[2].screen().contains("PETRO"));
        cs[2].press(0x3D);
        l.see(2, "Line 3, COM8: PETRO", 10);
        cs[2].press(0x3C);
        l.see(2, "Line 2, COM6: no telephone modem", 30);
        cs[2].press(0x01);
        l.see(2, "Somebody is on another line", 10);

        // One takes a file while the other writes a message
        l.type(0, "u");
        l.see(0, "press Alt+S", 20);
        l.alt(0, 0x1F);
        l.type(0, "modem.txt\r");
        l.type(1, "p");
        l.see(1, "Subject:", 5);
        l.type(1, "Two at once\r");
        l.see(1, "ends the message", 5);
        l.type(1, "It works.\r\r");
        l.see(1, "Save it", 5);
        l.type(1, "y");
        l.see(1, "Saved as message 1.", 10);
        assertFalse(cs[0].screen().contains("Thank you for the file."));
        l.see(0, "Thank you for the file.", 120);
        // Both take it at the same time
        for (int i = 0; i < 2; i++) {
            l.type(i, "d");
            l.see(i, "Download which", 10);
            l.type(i, "modem.txt\r");
            l.see(i, "press Alt+R", 20);
        }
        for (int i = 0; i < 2; i++) {
            l.alt(i, 0x13);
            l.see(i, "Where to?", 5);
            l.type(i, "copy" + i + ".txt\r");
        }
        for (int i = 0; i < 2; i++) {
            l.see(i, "The file was sent.", 150);
            l.type(i, "l");
            l.see(i, "PETRO: Two at once", 20);
            l.type(i, "g");
            l.see(i, "NO CARRIER", 30);
        }
        l.run(60);
        cs[2].press(0x01);
        l.see(2, "Esc quit", 5);
        l.run(60);
        l.type(2, "cls\r");
        l.type(2, "fc files\\modem.txt modem.txt\r");
        l.see(2, "B:\\>", 20);
        l.type(2, "dir files\r");
        l.see(2, "MODEM", 20);
        l.type(2, "bbs\r");
        l.see(2, "No telephone modem answers at COM1", 30);
        assertFalse(ms[2].answersCalls());
        assertFalse(ms[3].answersCalls());
    }

    private record Lines(Console[] computers, Runnable step) {
        void run(int ticks) {
            for (int i = 0; i < ticks; i++) {
                step.run();
            }
        }

        void type(int computer, String text) {
            for (char key : text.toCharArray()) {
                computers[computer].type(String.valueOf(key));
                run(2);
            }
        }

        void alt(int computer, int key) {
            computers[computer].machine.key(0x38);
            computers[computer].press(key);
            computers[computer].machine.key(0xB8);
            run(2);
        }

        void see(int computer, String text, int seconds) {
            for (int i = 0; i < seconds * Machine.TICKS_PER_SECOND; i++) {
                if (computers[computer].screen().contains(text)) {
                    return;
                }
                step.run();
            }
            throw new AssertionError("\"" + text + "\" did not appear at " + computer + ":\n"
                    + java.util.Arrays.stream(computers).map(Console::screen).collect(java.util.stream.Collectors.joining("\n=======\n")));
        }
    }

    private void run(int ticks) {
        for (int i = 0; i < ticks; i++) {
            tick();
        }
    }

    private void tick() {
        boolean calling = dialled.equals("102") && modems[0].isOffHook();
        boolean through = calling && modems[1].isOffHook();
        if (!modems[0].isOffHook()) {
            dialled = "";
        }
        for (int i = 0; i < 2; i++) {
            Console c = computers[i];
            Modem modem = modems[i];
            c.run(1);
            modem.tick(i == 1 && calling && !through, i == 1 || through ? Tone.OFF : calling ? Tone.RINGING : Tone.DIAL,
                    through ? modems[1 - i] : null);
            char key = modem.takeDialled();
            if (key != 0) {
                dialled += key;
            }
            var sent = new java.io.ByteArrayOutputStream();
            for (SerialEvent event : c.machine.takeSerial(IoPort.COM1)) {
                if (event.kind() == SerialEvent.Kind.DATA) {
                    sent.write(event.value());
                } else if (event.kind() == SerialEvent.Kind.LINES) {
                    modem.dataTerminalReady((event.value() & SerialEvent.DSR) != 0);
                }
            }
            modem.receive(sent.toByteArray());
            List<SerialEvent> answer = new ArrayList<>();
            answer.add(SerialEvent.lines(0, SerialEvent.DSR | (modem.isReady() ? SerialEvent.CTS : 0)
                    | (modem.hasCarrier() ? SerialEvent.DCD : 0)));
            for (byte b : modem.takeOutput()) {
                answer.add(SerialEvent.data(0, b & 0xFF, 12, SerialEvent.FORMAT_8N1));
            }
            c.machine.receiveSerial(IoPort.COM1, answer);
        }
    }

    private void see(Console c, String text, int seconds) {
        for (int i = 0; i < seconds * Machine.TICKS_PER_SECOND; i++) {
            if (c.screen().contains(text)) {
                return;
            }
            tick();
        }
        throw new AssertionError("\"" + text + "\" did not appear within " + seconds + " s:\n" + caller.screen()
                + "\n======== BBS\n" + board.screen());
    }

    /** Types while the other computer and the line go on. */
    private void type(Console c, String text) {
        for (char key : text.toCharArray()) {
            c.type(String.valueOf(key));
            run(2);
        }
    }

    private void alt(Console c, int key) {
        c.machine.key(0x38);
        c.press(key);
        c.machine.key(0xB8);
        run(2);
    }

    private void call() {
        type(board, "bbs\r");
        see(board, "waits for a call", 30);
        type(caller, "comm\r");
        see(caller, "OK", 20);
        alt(caller, 0x20);
        see(caller, "Dial which", 10);
        type(caller, "102\r");
        see(caller, "Your name:", 40);
    }

    private void join(String name) {
        type(caller, name + "\r");
        see(caller, "Join (Y/N)?", 10);
        type(caller, "y");
        see(caller, "real one here:", 10);
        type(caller, "Secret7\r");
        see(caller, "Once more:", 10);
        type(caller, "Secret7\r");
        see(caller, "Welcome, " + name.toUpperCase(), 20);
        see(caller, "G goodbye\n>", 10);
    }

    private static boolean contains(byte[] disk, String text) {
        return new String(disk, StandardCharsets.ISO_8859_1).contains(text);
    }

    @Test
    void messages() {
        call();
        join("bohdan");
        assertFalse(contains(floppies[1], "Secret7"));
        type(caller, "p");
        see(caller, "Subject:", 10);
        type(caller, "Diamonds for sale\r");
        see(caller, "ends the message", 10);
        type(caller, "Two stacks, ask at the tower.\r\r");
        see(caller, "Save it", 10);
        type(caller, "y");
        see(caller, "Saved as message 1.", 20);
        type(caller, "l");
        see(caller, "1990-12-24 10:3", 20);
        see(caller, "BOHDAN: Diamonds for sale", 10);
        type(caller, "g");
        see(caller, "NO CARRIER", 30);
        see(board, "Hayloft BBS 1.1 waits for a call.  L log in here   Esc quit\n\n", 20);

        // The owner reads and deletes it at the computer itself
        type(board, "l");
        see(board, "Your name:", 10);
        type(board, "olena\ry");
        see(board, "real one here:", 10);
        type(board, "x\r");
        see(board, "Once more:", 10);
        type(board, "x\r");
        see(board, "New messages: 1.", 20);
        type(board, "r\r");
        see(board, "Two stacks, ask at the tower.", 20);
        type(board, "q");
        type(board, "k");
        see(board, "Delete which", 10);
        type(board, "1\r");
        see(board, "Deleted.", 20);
        type(board, "g");

        // The caller comes back, first with a wrong password
        type(caller, "atdt102\r");
        see(caller, "CONNECT 9600", 60);
        run(40);
        type(caller, "bohdan\r");
        see(caller, "Password:", 10);
        type(caller, "wrong\r");
        see(caller, "That is not right.", 10);
        type(caller, "Secret7\r");
        see(caller, "call number 2. New messages: 0.", 20);
        type(caller, "w");
        see(caller, "OLENA", 20);
        type(caller, "l");
        run(60);
        assertTrue(caller.screen().contains("> L"));
        alt(caller, 0x23);
        see(board, "The caller hung up.", 20);
    }

    @Test
    void files() {
        call();
        join("ira");
        type(caller, "u");
        see(caller, "press Alt+S", 20);
        alt(caller, 0x1F);
        see(caller, "Send which file?", 10);
        type(caller, "modem.txt\r");
        see(caller, "Thank you for the file.", 120);
        type(caller, "f");
        see(caller, "MODEM.TXT", 20);
        type(caller, "d");
        see(caller, "Download which", 10);
        type(caller, "modem.txt\r");
        see(caller, "press Alt+R", 20);
        alt(caller, 0x13);
        see(caller, "Where to?", 5);
        type(caller, "\r");
        see(caller, "Overwrite (Y/N)?", 40);
        type(caller, "y");
        see(caller, "The file was sent.", 120);
        type(caller, "d");
        type(caller, "..\r");
        see(caller, "No such file.", 10);
        type(caller, "d");
        see(caller, "> D\nDownload which", 10);
        type(caller, "con\r");
        see(caller, "file? con\nNo such file.", 20);
        type(caller, "u");
        see(caller, "press Alt+S", 20);
        run(60);
        alt(caller, 0x1F);
        type(caller, "modem.txt\r");
        see(caller, "stopped.", 40);
        see(caller, "with this name already", 40);

        // The line breaks in the middle of a file
        type(caller, "d");
        run(20);
        type(caller, "modem.txt\r");
        run(100);
        modems[0].receive(new byte[0]);
        modems[0].start();
        see(board, "The caller hung up.", 40);
        see(board, "Esc quit\n\n", 20);
        type(board, "\033");
        run(40);
        type(board, "cls\r");
        see(board, "B:\\>", 10);
        assertFalse(modems[1].answersCalls());
    }

    @Test
    void telephoneBook() {
        type(caller, "comm\r");
        see(caller, "OK", 20);
        for (String[] entry : new String[][] {{"Tower BBS", "102"}, {"Farm", "0,55-1"}}) {
            alt(caller, 0x1E);
            see(caller, "Name for", 10);
            type(caller, entry[0] + "\r");
            type(caller, entry[1] + "\r");
            see(caller, "Added.", 20);
            run(20);
        }
        alt(caller, 0x20);
        see(caller, "Tower_BBS 102\nFarm 0,55-1", 20);
        type(caller, "farm\r");
        see(caller, "ATDT0,55-1", 20);
        type(caller, " ");
        run(20);
        alt(caller, 0x20);
        run(20);
        type(caller, "tow\r");
        see(caller, "ATDT102", 20);
        type(caller, " ");
        run(20);
        alt(caller, 0x20);
        run(20);
        type(caller, "nobody\r");
        see(caller, "Not in the telephone book", 20);
        type(caller, "at&v\r");
        see(caller, "S37:009", 10);
        alt(caller, 0x2D);
        see(caller, "B:\\>", 10);
    }
}
