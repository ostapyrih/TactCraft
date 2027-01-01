package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The windows of a palmtop, which come on a memory card. */
class PocketViknaTest {
    private static final int ESC = 0x01, ENTER = 0x1C, F2 = 0x3C, ALT = 0x38;

    @TempDir
    Path folder;
    private Console c;
    private LocalDateTime time = LocalDateTime.of(1993, 5, 14, 12, 28, 0);

    /** The disk of a palmtop on which the card of the programmer has been installed. */
    private static byte[] installed;

    private static synchronized byte[] installed(Path folder) throws Exception {
        if (installed == null) {
            Path image = folder.resolve("installing.img");
            Files.copy(Path.of(System.getProperty("freedos.image")).resolveSibling("palmtop.img"), image);
            try (FileDisk disk = new FileDisk(DiskGeometry.PALMTOP_2MB, image)) {
                Console c = new Console(new Machine(new Machine.Config(Machine.XT_SPEED, 640, VideoCard.CGA, List.of(FloppyType.CARD),
                        List.of(disk), List.of(IoPort.COM1), new byte[128], () -> LocalDateTime.of(1993, 5, 14, 12, 0))));
                c.machine.setBattery(new BatteryGauge(100, false, false, 120));
                c.await("C:\\>", 90);  // a new one has nothing but DOS
                c.type("dir \\freedos\\v*.com\r");
                c.await("File not found", 20);
                c.machine.insertFloppy(0, new MemoryDisk(DiskGeometry.CARD_512K,
                        Files.readAllBytes(Path.of(System.getProperty("software"), "pocket.img")), true));
                c.type("a:\rinstall\r");
                c.await("Type VIKNA to open it", 60);
                c.run(60);
            }
            installed = Files.readAllBytes(image);
        }
        return installed;
    }

    private void boot() throws Exception {
        Path image = folder.resolve("palmtop.img");
        Files.write(image, installed(folder));
        c = new Console(new Machine(new Machine.Config(Machine.XT_SPEED, 640, VideoCard.CGA, List.of(FloppyType.F720K),
                List.of(new FileDisk(DiskGeometry.PALMTOP_2MB, image)), List.of(IoPort.COM1), new byte[128], () -> time)));
        c.machine.setBattery(new BatteryGauge(87, false, false, 110));
        see("Version 1.0", 90);
        see("Phone book");  // the sign is gone
        c.run(5);
    }

    /** Reads the characters in a picture of two colours, whatever of them is the paper. */
    static String text(Machine machine) {
        ScreenFrame frame = machine.frame();
        if (!frame.isGraphics() || !frame.isValid() || frame.isBlank()) {
            return "";
        }
        int[] pixels = new int[frame.width() * frame.height()];
        ScreenRenderer.render(frame, true, pixels);
        byte[] font;
        try (var in = PocketViknaTest.class.getResourceAsStream("/tactcraft/emulator/font_8x8.bin")) {
            font = in.readAllBytes();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        StringBuilder text = new StringBuilder();
        for (int row = 0; row < 25; row++) {
            for (int column = 0; column < 80; column++) {
                char found = '#';
                for (int letter = 32; letter < 127 && found == '#'; letter++) {
                    int same = 0, other = 0;
                    for (int y = 0; y < 8; y++) {
                        int bits = 0;
                        for (int x = 0; x < 8; x++) {
                            bits |= (pixels[(row * 8 + y) * 640 + column * 8 + x] & 0xFF) > 100 ? 0 : 0x80 >> x;
                        }
                        same += bits == (font[letter * 8 + y] & 0xFF) ? 1 : 0;
                        other += bits == (~font[letter * 8 + y] & 0xFF) ? 1 : 0;
                    }
                    found = same == 8 || other == 8 ? (char) letter : found;
                }
                text.append(found);
            }
            text.append('\n');
        }
        return text.toString();
    }

    private void see(String text) { see(text, 20); }

    private void see(String text, int seconds) {
        for (int i = 0; i < seconds * 5; i++) {
            if (text(c.machine).contains(text)) {
                return;
            }
            c.run(4);
        }
        throw new AssertionError("no \"" + text + "\":\n" + text(c.machine) + c.screen());
    }

    private void shot(String name) throws Exception {
        ScreenFrame frame = c.machine.frame();
        BufferedImage picture = new BufferedImage(frame.width(), frame.height(), BufferedImage.TYPE_INT_RGB);
        int[] pixels = new int[frame.width() * frame.height()];
        ScreenRenderer.render(frame, true, pixels);
        picture.setRGB(0, 0, frame.width(), frame.height(), pixels, 0, frame.width());
        Path target = Path.of("build/screens/pocket_" + name + ".png");
        Files.createDirectories(target.getParent());
        ImageIO.write(picture, "png", target.toFile());
    }

    private void tap(int column, int row) {
        c.machine.pen(column * 8 + 4, row * 8 + 4, true);
        c.run(2);
        c.machine.pen(column * 8 + 4, row * 8 + 4, false);
        c.run(2);
    }

    private void tap(String text) {
        int at = text(c.machine).indexOf(text);
        assertTrue(at >= 0, text + " is not there:\n" + text(c.machine));
        tap(at % 81 + text.length() / 2, at / 81);
    }

    private void toDos() {
        c.machine.key(ALT);
        c.press(0x2D);
        c.machine.key(ALT | 0x80);
        see("Go to DOS?");
        c.type("y");
        c.await(">", 20);
    }

    private void insert(String image) throws Exception {
        c.machine.insertFloppy(0, new MemoryDisk(FloppyType.F720K.geometry(), Files.readAllBytes(Path.of(System.getProperty("software"), image)), true));
    }

    @Test
    void theCardHasItsOwnPictureAndName() throws Exception {
        boot();
        see("Card A:");
        see("Disk C:");
        shot("card");
    }

    @Test
    void startsWithThePalmtop() throws Exception {
        boot();
        c.run(60);
        shot("desktop");
        see("87%");
        c.machine.setBattery(new BatteryGauge(42, true, true, BatteryGauge.UNKNOWN));
        see("42%");
        tap("Calculator");
        see("Calculator");
        c.type("12*12=");
        see("144");
        shot("calc");
        c.press(ESC);
        see("Disk C:");
        tap("File");
        see("Mark");
        shot("menu");
        tap(70, 20);
        tap("Disk C:");
        see("Esc Desktop");
        c.run(20);
        shot("folder");
        tap("FREEDOS");
        c.run(30);
        tap("FREEDOS");
        see("BATTERY.COM");
        tap("Esc Desktop");
        see("Date book");
        tap("DOS prompt");
        c.await("C:\\FREEDOS>", 20);
        c.type("exit\r");
        see("Date book");
        toDos();
    }

    @Test
    void writesDatesAndBeeps() throws Exception {
        boot();
        tap("Date book");
        see("Nothing to do");
        for (String entry : List.of("12:30 Feed the cow", "buy bread", "12:30 Close the gate", "9:05 Wake up")) {
            c.press(ENTER);
            see("At that time Vikna beeps");
            c.type(entry + "\r");
            see(entry.substring(entry.length() - 8));
            c.run(20);
        }
        String all = text(c.machine);
        assertTrue(all.indexOf("09:05 Wake up") < all.indexOf("12:30 Feed the cow") && all.indexOf("Feed the cow") < all.indexOf("Close the gate"), all);
        shot("dates");
        see("1993-05-14 12:30 Feed the cow", 200);  // over the window of the program itself
        shot("reminder");
        c.press(ENTER);
        see("1993-05-14 12:30 Close the gate");
        c.press(ENTER);
        see("Today");
        c.press(ESC);
        see("Disk C:");
        c.run(200);
        assertFalse(text(c.machine).contains("the gate"), text(c.machine));
        // Another day, from the desktop
        tap("Date book");
        see("May 1993");
        c.press(0x4D);
        see("1993-05-15");
        c.press(0x50);
        c.press(0x50);
        c.press(0x50);
        see("1993-06-05");
        c.press(ESC);
        toDos();
        c.type("type \\freedos\\datebook.txt\r");
        c.await("1993-05-14 --:-- buy bread", 10);
    }

    /** A telephone in its cradle, as far as the phone book needs it. Returns everything that it was told. */
    private String telephone(int ticks, StringBuilder told, StringBuilder line) {
        for (int i = 0; i < ticks; i++) {
            c.run(1);
            StringBuilder answer = new StringBuilder();
            for (SerialEvent event : c.machine.takeSerial(IoPort.COM1)) {
                if (event.kind() != SerialEvent.Kind.DATA) {
                    continue;
                }
                char letter = (char) event.value();
                told.append(letter);
                if (letter == 0x1A) {
                    line.setLength(0);
                    answer.append("\r\n+CMGS: 1\r\n\r\nOK\r\n");
                } else if (letter == '\r') {
                    String command = line.toString().strip();
                    line.setLength(0);
                    if (command.startsWith("AT+CMGS")) {
                        answer.append("\r\n> ");
                    } else if (command.startsWith("AT+CMGL")) {
                        answer.append("\r\n+CMGL: 1,\"REC UNREAD\",\"0677654321\"\r\nThe cow is fed\r\n\r\nOK\r\n");
                    } else if (command.startsWith("ATD")) {
                        answer.append("\r\nNO CARRIER\r\n");
                    } else if (command.startsWith("AT")) {
                        answer.append("\r\nOK\r\n");
                    }
                } else {
                    line.append(letter);
                }
            }
            List<SerialEvent> events = new java.util.ArrayList<>();
            for (byte b : answer.toString().getBytes(StandardCharsets.US_ASCII)) {
                events.add(SerialEvent.data(0, b, 12, SerialEvent.FORMAT_8N1));
            }
            c.machine.receiveSerial(IoPort.COM1, events);
        }
        return told.toString();
    }

    @Test
    void writesMessagesFromThePhoneBook() throws Exception {
        boot();
        StringBuilder told = new StringBuilder(), line = new StringBuilder();
        tap("Phone book");
        see("Nobody is here");
        c.type("n");
        c.run(20);
        shot("phones_new");
        c.type("Olena K\r");
        c.run(20);
        c.type("0671234567\r");
        see("0671234567");
        c.type("m");
        telephone(60, told, line);
        shot("phones_message");
        c.type("Feed the cow\r");
        telephone(20, told, line);
        c.press(ENTER);
        telephone(20, told, line);
        shot("phones_ask");
        c.type("y");
        telephone(200, told, line);
        shot("phones_sent");
        assertTrue(told.toString().contains("0671234567") && told.toString().contains("Feed the cow\u001a"), told + "\n" + text(c.machine));
        c.press(ENTER);
        telephone(40, told, line);
        c.type("r");
        telephone(200, told, line);
        shot("phones_read");
        see("The cow is fed");
        see("From 0677654321");
        c.press(ESC);
        telephone(40, told, line);
        c.type("c");
        telephone(200, told, line);
        shot("phones_call");
        assertTrue(told.toString().contains("ATDT0671234567"), told + "\n" + text(c.machine));
        for (int i = 0; i < 3 && !text(c.machine).contains("Disk C:"); i++) {
            c.press(ESC);
            telephone(40, told, line);
        }
        toDos();
        c.type("type \\freedos\\haycomm.dir\r");
        c.await("Olena_K", 10);
    }

    /** The pen draws, and the card is of use in a PC, too. */
    @Test
    void paintsWithThePen() throws Exception {
        boot();
        toDos();
        insert("fun_720.img");
        c.type("copy a:paint.com c:\\freedos\r");
        c.await("paint.com\nC:", 60);
        c.type("vikna\r");
        see("Paintbrush", 60);
        c.run(5);
        tap("Paintbrush");
        see("Pencil");
        c.run(40);
        long before = dark();
        c.machine.pen(200, 60, true);
        for (int i = 0; i < 20; i++) {
            c.run(2);
            c.machine.pen(200 + i * 8, 60 + i * 4, true);
        }
        c.machine.pen(0, 0, false);
        c.run(20);
        shot("paint");
        assertTrue(dark() - before > 100, "nothing is drawn: " + before + ", " + dark());
    }

    /** Dark points on the paper of Paintbrush. */
    private long dark() {
        ScreenFrame frame = c.machine.frame();
        int[] pixels = new int[frame.width() * frame.height()];
        ScreenRenderer.render(frame, true, pixels);
        long dark = 0;
        for (int y = 48; y < 150; y++) {
            for (int x = 170; x < 450; x++) {
                dark += (pixels[y * 640 + x] & 0xFF) < 100 ? 1 : 0;
            }
        }
        return dark;
    }

    @Test
    void cardInstallsOnlyTheBooksOnAPc() throws Exception {
        Path image = folder.resolve("pc.img");
        Files.copy(Path.of(System.getProperty("freedos.image")).resolveSibling("palmtop.img"), image);
        c = new Console(new Machine(new Machine.Config(Machine.XT_SPEED, 640, VideoCard.CGA, List.of(FloppyType.CARD),
                List.of(new FileDisk(DiskGeometry.PALMTOP_2MB, image)), List.of(), new byte[128], () -> time)));
        c.await("C:\\>", 90);
        c.machine.insertFloppy(0, new MemoryDisk(DiskGeometry.CARD_512K, Files.readAllBytes(Path.of(System.getProperty("software"), "pocket.img")), true));
        c.run(60);
        c.type("a:\rinstall\r");
        c.await("This is no palmtop", 60);
        c.type("cls\rdir c:\\freedos\r");
        c.await("PHONES", 20);
        c.run(60);
        assertFalse(c.screen().contains("NOTEPAD"), c.screen());
    }

    /** An XT is slow, but nobody should wait for long. */
    @Test
    void isFastEnough() throws Exception {
        boot();
        for (String[] program : new String[][] {{"Date book", "Today"}, {"Phone book", "Read messages"}, {"Calculator", "0"}, {"Notepad", "Esc Exit"}}) {
            long start = c.ticks;
            tap(program[0]);
            see(program[1]);
            long ticks = c.ticks - start;
            c.run(20);
            start = c.ticks;
            c.press(ESC);
            see("Alt+X DOS");
            see("Disk C:");
            long back = c.ticks - start;
            assertTrue(ticks <= 40 && back <= 40, program[0] + " takes " + ticks + " and " + back + " ticks");
            c.run(40);
        }
    }

    /** Programs with windows need nothing that a palmtop does not have. */
    @Test
    void runsProgramsForVikna() throws Exception {
        boot();
        toDos();
        for (String floppy : List.of("comm_720.img", "pbx_720.img", "bbs_720.img", "operator_720.img", "sound_720.img", "fun_720.img",
                "workgroups_720.img")) {
            insert(floppy);
            c.type("a:\rcls\rinstall\r");
            c.await("A:\\>\n", 200);
            c.run(60);
            c.await("A:\\>", 60);
        }
        for (String floppy : List.of("novakdos_720.img", "net_720.img")) {
            insert(floppy);
            c.type("cls\rcopy vm*.com c:\\freedos\r");
            c.await("A:\\>", 60);
            c.run(200);
        }
        insert("novakdos_720.img");
        c.type("cls\rcopy vt*.com c:\\freedos\r");
        c.run(300);
        c.type("c:\rcls\rdir freedos\\*.com /w\r");
        c.run(200);
        c.type("vikna\r");
        see("Date book", 60);
        c.run(40);
        shot("desktop_full");
        StringBuilder failed = new StringBuilder();
        for (String program : List.of("vcomm", "vrepo", "vpbx", "vbbs", "vmsc", "vmail", "vtalk", "vmozaika", "vplay", "workgrp",
                "notepad", "paint", "clock", "calc", "cards", "mines", "datebook", "phones")) {
            c.press(F2);
            see("Run", 5);
            c.run(10);
            long start = c.ticks;
            c.type(program + "\r");
            c.run(program.equals("clock") ? 900 : 120);
            shot("program_" + program);
            String seen = text(c.machine);
            for (int i = 0; i < 4 && !text(c.machine).contains("F2 Run"); i++) {
                c.press(ESC);
                c.run(50);
                if (text(c.machine).contains("Yes")) {
                    c.type("y");
                    c.run(50);
                }
            }
            if (!text(c.machine).contains("F2 Run")) {
                failed.append(program).append(" does not end:\n").append(text(c.machine)).append(c.screen());
                break;
            }
        }
        assertTrue(failed.isEmpty(), failed::toString);
    }
}
