package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import tactcraft.telephone.Exchange;
import tactcraft.telephone.HomeRegister;
import tactcraft.telephone.MobileSwitch;
import tactcraft.telephone.Modem;
import tactcraft.telephone.Tone;

/** The programs for Vikna that exist for DOS, too. Both have to share their settings. */
class WindowProgramsTest {
    private static final int ESC = 0x01, ENTER = 0x1C, F2 = 0x3C, F3 = 0x3D, F4 = 0x3E, F5 = 0x3F, F6 = 0x40, UP = 0x48, DOWN = 0x50,
            ALT = 0x38;

    /** What happens around the computers in a tick. */
    private Runnable world = () -> {};

    private static MemoryDisk floppy(FloppyType type, String name) throws Exception {
        return new MemoryDisk(type.geometry(), Files.readAllBytes(Path.of(System.getProperty("software"), name)), false);
    }

    /** Vikna on the desktop, with the floppy of the program in drive B. */
    private static Console boot(VideoCard card, String software) throws Exception {
        Console c = bootDos(card, software);
        c.type("a:vikna\r");
        return c;
    }

    private static Console bootDos(VideoCard card, String software) throws Exception {
        Console c = new Console(new Machine(new Machine.Config(Processor.I80286, Machine.AT_SPEED, 640, card,
                List.of(FloppyType.F360K, FloppyType.F1200K), List.of(), List.of(IoPort.COM1, IoPort.SOUND_IRQ7), new byte[128],
                () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
        c.machine.insertFloppy(0, new MemoryDisk(FloppyType.F360K.geometry(),
                Files.readAllBytes(Path.of(System.getProperty("freedos.image"))), false));
        c.machine.insertFloppy(1, floppy(FloppyType.F1200K, "vikna2.img"));
        c.await("Press any key", 60);
        c.press(ESC);
        c.await("A:\\>", 30);
        c.type("b:\rcls\r");
        c.await("B:\\>", 10);
        c.type("copy vikna.com a:\r");
        c.await("=>> a:vikna.com\nB:", 60);  // the floppy stays in until all of it is read
        c.machine.insertFloppy(1, floppy(FloppyType.F360K, software));
        c.type("set path=b:\\\r");
        c.run(20);
        return c;
    }

    private void run(int ticks, Console... computers) {
        for (int i = 0; i < ticks; i++) {
            for (Console c : computers) {
                c.run(1);
            }
            world.run();
        }
    }

    private static String text(Console c) { return c.machine.frame().isGraphics() ? ViknaTest.picture(c.machine.frame()) : c.screen(); }

    private void see(Console c, String text, Console... others) {
        for (int i = 0; i < 30 * Machine.TICKS_PER_SECOND; i++) {
            if (i % 4 == 0 && text(c).contains(text)) {
                return;
            }
            if (i % 4 == 0) {
                java.util.concurrent.locks.LockSupport.parkNanos(1_000_000);  // the other threads
            }
            run(1, c);
            run(1, others);
        }
        throw new AssertionError("\"" + text + "\" did not appear:\n" + text(c));
    }

    private void type(Console c, String text) {
        for (char key : text.toCharArray()) {
            c.type(String.valueOf(key));
            run(2, c);
        }
        run(8, c);
    }

    private void press(Console c, int... keys) {
        for (int key : keys) {
            c.press(key);
            run(4, c);
        }
    }

    private void shot(Console c, String name) throws Exception {
        if (c.machine.frame().isGraphics()) {
            VgaTest.shot(c.machine.frame(), name);
        }
    }

    private static byte[] sent(Console c) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (SerialEvent event : c.machine.takeSerial(IoPort.COM1)) {
            if (event.kind() == SerialEvent.Kind.DATA) {
                out.write(event.value());
            }
        }
        return out.toByteArray();
    }

    private static void give(Console c, byte[] bytes) {
        List<SerialEvent> events = new ArrayList<>();
        for (byte b : bytes) {
            events.add(SerialEvent.data(0, b, 12, SerialEvent.FORMAT_8N1));
        }
        c.machine.receiveSerial(IoPort.COM1, events);
    }

    /** The window stays alive while the music plays. */
    @Test
    void musicInAWindow() throws Exception {
        Console c = boot(VideoCard.EGA, "sound.img");
        see(c, "Music");
        type(c, "m");
        press(c, ENTER);
        see(c, "MINUET");
        c.machine.takeSound();
        shot(c, "play-list");
        press(c, DOWN, ENTER);
        List<CardSound> heard = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            c.run(1);
            heard.add(c.machine.takeSound());
        }
        shot(c, "play-playing");
        assertTrue(heard.stream().mapToInt(sound -> sound.writes().length).sum() > 200, "nothing plays: " + text(c));
        press(c, ESC, ESC);
        run(40, c);
        assertFalse(text(c).contains("MINUET"), text(c));
        for (int i = 0; i < 20; i++) {
            c.run(1);
        }
        c.machine.takeSound();
        c.run(20);
        assertEquals(0, c.machine.takeSound().writes().length, "it should be quiet");
    }

    @Test
    void repoInAWindow(@org.junit.jupiter.api.io.TempDir Path directory) throws Exception {
        var web = new tactcraft.archive.FakeGitHub();
        long[] later = {0};
        try (var catalog = new tactcraft.archive.Catalog(directory, web, () -> System.currentTimeMillis() + later[0],
                new tactcraft.archive.Catalog.Settings("tactcraft-software", List.of(), List.of(), 8_000_000, 8_000_000))) {
            var game = new tactcraft.archive.GitHub(web, directory.resolve("key.json"), System::currentTimeMillis, ms -> { });
            var port = new tactcraft.archive.ArchivePort(new tactcraft.archive.Library(directory.resolve("library"), 4_000_000), catalog.shelf("port"),
                    System::currentTimeMillis, () -> true, web.yes(game, new ArrayList<>()));
            Console c = boot(VideoCard.EGA, "dev.img");
            world = () -> {
                port.receive(sent(c));
                port.tick(tactcraft.archive.ArchivePort.Kind.COMPUTER, false);
                give(c, port.takeOutput(48));
            };
            see(c, "GitHub");
            type(c, "g");
            press(c, ENTER);
            see(c, "Keeps the program in this folder");
            alt(c, 0x21);
            see(c, "Folder with one program");
            for (int i = 0; i < 6; i++) {
                press(c, 0x0E);
            }
            type(c, "snake\r");
            see(c, "B:\\SNAKE");
            shot(c, "repo-empty");
            alt(c, 0x16);
            see(c, "Your name in Minecraft");
            type(c, "Ivan\r");
            see(c, "Hello, Ivan!");
            run(20, c);
            alt(c, 0x31);
            see(c, "Name of the new program");
            type(c, "snake\r");
            see(c, "for computers (G/P)?");
            type(c, "p\r");
            see(c, "One line about it");
            type(c, "Eats apples\r");
            see(c, "What does it need");
            type(c, "\r");
            see(c, "github.com/Ivan/snake is ready");
            see(c, "Here is something to begin with");
            shot(c, "repo");
            run(20, c);  // the command has to end before a button starts another
            alt(c, 0x30);
            see(c, "It is ready.");
            shot(c, "repo-built");
            // All programs, more than a screen
            for (int i = 10; i < 50; i++) {
                web.push("Olena/game" + i, "x", "GAME.TXT", ("Game " + i).getBytes());
                web.push("Olena/game" + i, "x", "tactcraft.json", ("{\"name\":\"GAME" + i + "\",\"title\":\"Number " + i + "\",\"files\":[\"GAME.TXT\"]}").getBytes());
            }
            later[0] = 3_600_000;
            run(20, c);  // the command before has to end first
            alt(c, 0x1E);
            see(c, " of 4");
            see(c, "Olena/game10");
            assertFalse(c.screen().contains("Olena/game49"), c.screen());
            shot(c, "repo-list");
            press(c, 0x4F);
            see(c, "Olena/game49");
            assertFalse(c.screen().contains("Olena/game10"), c.screen());
            press(c, 0x47);
            see(c, "Olena/game10");
            for (int i = 0; i < 30; i++) {
                press(c, DOWN);
            }
            shot(c, "repo-down");
            alt(c, 0x21);
            see(c, "Part of a name");
            type(c, "number 33\r");
            see(c, "1 of 1");
            alt(c, 0x1F);
            see(c, "Folder for it");
            see(c, "B:\\GAME33");
            press(c, ENTER);
            see(c, "newest version of Olena/game33");
            shot(c, "repo-got");
            run(20, c);
            alt(c, 0x1E);
            see(c, "Olena/game10");
            press(c, ENTER);
            see(c, "It is in B:\\GAME10.");
            shot(c, "repo-installed");
            run(40, c);  // Esc before the end of a command only stops the command
            press(c, ESC);
            see(c, "Editor");
        }
    }

    private void alt(Console c, int key) {
        c.machine.key(ALT);
        press(c, key);
        c.machine.key(ALT + 0x80);
        run(4, c);
    }

    @Test
    void exchangeInColour() throws Exception { exchange(VideoCard.EGA); }

    @Test
    void exchangeOnAGreenScreen() throws Exception { exchange(VideoCard.MDA); }

    private void exchange(VideoCard card) throws Exception {
        Exchange exchange = new Exchange();
        Console c = boot(card, "pbx.img");
        world = () -> {
            exchange.receive(sent(c));
            give(c, exchange.takeOutput());
        };
        exchange.start();
        see(c, "Exchange");
        assertEquals(text(c).indexOf("Exchange"), text(c).lastIndexOf("Exchange"), "only one of the two");
        type(c, "e");
        press(c, ENTER);
        see(c, "The exchange is ready");
        see(c, "Command:");

        exchange.hook(0, true);
        run(15, c);
        see(c, "dialling");
        for (char digit : "102".toCharArray()) {
            exchange.digit(0, digit);
            run(8, c);
        }
        see(c, "101 calls 102");
        exchange.hook(1, true);
        see(c, "102 answers");
        see(c, "talks");
        assertEquals(1, exchange.peer(0));

        press(c, DOWN, DOWN, F2);  // line 3 gets another number while the others talk
        see(c, "Its new number");
        type(c, "777\r");
        see(c, "NUM 03 777");
        see(c, "Done. SAVE keeps it.");
        press(c, F3);
        type(c, "104\r");
        see(c, "FWD 777 104");
        press(c, DOWN, F4);
        see(c, "barred");
        shot(c, "vpbx");
        press(c, F5);
        see(c, "Saved.");
        exchange.hook(0, false);
        see(c, "101 -> 102");
        exchange.hook(1, false);
        press(c, ESC);
        see(c, "Nobody can call then");
        type(c, "y");
        see(c, "Disk A:");
        run(20, c);
        c.machine.key(ALT);
        c.press(0x2D);
        c.machine.key(ALT | 0x80);
        run(20, c);
        if (text(c).contains("(Y)")) {
            type(c, "y");
        }
        c.await("B:\\>", 20);

        type(c, "cls\rpbx\r");  // the version for DOS goes on with it
        see(c, "The exchange is ready");
        type(c, "list\r");
        see(c, "03    777     -         to 104");
        assertTrue(c.screen().contains("04    104     -         barred"), c.screen());
        type(c, "num 5 888\rsave\r");
        see(c, "Saved.");
        type(c, "exit\r");
        type(c, "cls\rdir *.cfg\r");
        see(c, "1 file(s)");
        type(c, "type pbx.log\r");
        see(c, "101 -> 102");
        type(c, "vpbx\r");
        see(c, "requires MidSoft Vikna");
        type(c, "a:vikna\r");
        see(c, "Exchange");
        type(c, "e");
        press(c, ENTER);
        see(c, "888");
        see(c, "777");
    }

    @Test
    void switchingCentre() throws Exception {
        HomeRegister home = new HomeRegister();
        for (int i = 0; i < 3; i++) {
            home.issue(HomeRegister.Kind.SIM);
        }
        MobileSwitch centre = new MobileSwitch(new MobileSwitch.Network() {
            @Override
            public String find(String number) { return home.find(number) == null ? "NONE" : "ON"; }

            @Override
            public String ring(String number, String from) { return null; }

            @Override
            public void tell(String number, MobileSwitch.News news) {}

            @Override
            public String store(String from, String to, String text) { return home.store(null, from, to, text); }

            @Override
            public Exchange exchange() { return null; }

            @Override
            public List<String> status() { return List.of("LINK 1 HLR ON", "LINK 2 TOWER ON"); }
        });
        Console c = boot(VideoCard.EGA, "operator.img");
        world = () -> {
            centre.receive(sent(c));
            give(c, centre.takeOutput());
            centre.tick();
        };
        centre.start();
        see(c, "Mobile net");
        type(c, "m");
        press(c, ENTER);
        shot(c, "vmsc_start");
        see(c, "The switching centre is ready");
        see(c, "none now");
        press(c, F3);
        see(c, "From which number to which");
        type(c, "5001 5002\r");
        see(c, "FWD 5001 5002");
        press(c, F3);
        type(c, "5003 5001\r");
        press(c, F2);
        type(c, "5002\r");
        see(c, "FIND 5002");
        press(c, F6);
        see(c, "Saved.");
        centre.dial("5002", "5003");
        run(40, c);
        shot(c, "vmsc");
        press(c, DOWN, F4);
        see(c, "FWD 5003 -");
        press(c, ESC);
        type(c, "y");
        see(c, "Disk A:");
    }

    /** The example for players, made with the assembler from its floppy. */
    @Test
    void ownWindow() throws Exception {
        Console c = bootDos(VideoCard.EGA, "dev.img");
        c.type("cls\rbuild window\r");
        c.await("window.com is ready", 300);
        c.type("a:vikna\r");
        see(c, "Disk B:");
        press(c, F2);
        type(c, "window\r");
        see(c, "Clicks so far: 0");
        press(c, ENTER, ENTER);
        see(c, "Clicks so far: 2");
        shot(c, "window");
        press(c, ESC);
        see(c, "Disk B:");
    }

    // ---- Two computers with modems ----

    private final Modem[] modems = {new Modem(), new Modem()};
    private Console[] both;
    private String dialled = "";

    private void line() {
        boolean calling = dialled.equals("102") && modems[0].isOffHook();
        boolean through = calling && modems[1].isOffHook();
        if (!modems[0].isOffHook()) {
            dialled = "";
        }
        for (int i = 0; i < 2; i++) {
            Modem modem = modems[i];
            modem.tick(i == 1 && calling && !through, i == 1 || through ? Tone.OFF : calling ? Tone.RINGING : Tone.DIAL,
                    through ? modems[1 - i] : null);
            char key = modem.takeDialled();
            if (key != 0) {
                dialled += key;
            }
            ByteArrayOutputStream sent = new ByteArrayOutputStream();
            for (SerialEvent event : both[i].machine.takeSerial(IoPort.COM1)) {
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
            both[i].machine.receiveSerial(IoPort.COM1, answer);
        }
    }

    private void see2(int i, String text) {
        for (int n = 0; n < 60 * Machine.TICKS_PER_SECOND; n++) {
            if (n % 5 == 0 && text(both[i]).contains(text)) {
                return;
            }
            tick2(1);
        }
        throw new AssertionError("\"" + text + "\" did not appear:\n" + text(both[i]) + "\n==== the other one\n" + text(both[1 - i]));
    }

    private void tick2(int ticks) {
        for (int i = 0; i < ticks; i++) {
            both[0].run(1);
            both[1].run(1);
            line();
        }
    }

    private void type2(int i, String text) {
        for (char key : text.toCharArray()) {
            both[i].type(String.valueOf(key));
            tick2(2);
        }
        tick2(5);
    }

    private void press2(int i, int key) {
        both[i].press(key);
        tick2(5);
    }

    private void alt2(int i, int key) {
        both[i].machine.key(ALT);
        both[i].press(key);
        both[i].machine.key(ALT | 0x80);
        tick2(5);
    }

    @Test
    void modems() throws Exception {
        both = new Console[] {boot(VideoCard.EGA, "comm.img"), boot(VideoCard.EGA, "bbs.img")};
        see2(1, "BBS");
        type2(1, "b");
        press2(1, ENTER);
        see2(1, "waits for a call.");
        see2(0, "Modem calls");
        type2(0, "m");
        press2(0, ENTER);
        see2(0, "OK");
        see2(0, "no call");
        alt2(0, 0x1E);
        see2(0, "Name for the telephone book");
        type2(0, "tower\r");
        see2(0, "Its number");
        type2(0, "102\r");
        see2(0, "Added.");
        alt2(0, 0x20);
        see2(0, "Telephone book");
        see2(0, "tower");
        shot(both[0], "vcomm_book");
        press2(0, ENTER);
        see2(0, "COMM - connected");
        see2(0, "Your name:");
        see2(1, "somebody has called");
        type2(0, "bohdan\r");
        see2(0, "Join (Y/N)?");
        type2(0, "y");
        see2(0, "real one here:");
        type2(0, "x\r");
        see2(0, "Once more:");
        type2(0, "x\r");
        see2(0, "Welcome, BOHDAN");
        see2(1, "BOHDAN");
        type2(0, "u");
        see2(0, "Alt+S.");
        alt2(0, 0x1F);
        see2(0, "Send which file?");
        type2(0, "mobile.txt\r");
        see2(0, "The file has arrived.");
        see2(1, "Thank you for the file.");
        type2(0, "\rf");
        see2(0, "MOBILE.TXT");
        shot(both[0], "vcomm");
        shot(both[1], "vbbs");
        type2(0, "g");
        see2(0, "no call");
        see2(1, "waits for a call.");
        type2(1, "l");
        see2(1, "Your name:");
        type2(1, "bohdan\rx\r");
        see2(1, "People");
        shot(both[1], "vbbs_here");
        press2(1, ESC);
        see2(1, "Log in here");
        press2(1, ESC);
        see2(1, "Disk A:");
        press2(0, ESC);
        see2(0, "Disk A:");
        assertFalse(text(both[0]).contains("Hayloft"));
    }
}
