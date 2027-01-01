package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** The graphical shell. Most of it is tested on a green screen. */
class ViknaTest {
    private static final int ESC = 0x01, ENTER = 0x1C, LEFT = 0x4B, RIGHT = 0x4D, UP = 0x48, DOWN = 0x50, HOME = 0x47, END = 0x4F,
            F2 = 0x3C, F4 = 0x3E, F5 = 0x3F, F6 = 0x40, F7 = 0x41, F8 = 0x42, F9 = 0x43, F10 = 0x44, ALT = 0x38;

    private Console c;

    /** @param office whether the editor has been copied from the Office floppy */
    private void boot(VideoCard card, boolean office) throws Exception {
        c = new Console(new Machine(new Machine.Config(Processor.I80286, Machine.AT_SPEED, 640, card, List.of(FloppyType.F360K, FloppyType.F1200K),
                List.of(), List.of(IoPort.COM1), new byte[128], () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
        c.machine.insertFloppy(0, disk("freedos.image", ""));
        c.machine.insertFloppy(1, disk("software", "office.img"));
        c.await("Press any key", 60);
        c.press(ESC);
        c.await("A:\\>", 30);
        if (office) {
            c.type("copy b:edit.com a:\r");
            c.await("=>> a:edit.com\nA:", 30);
            c.run(60);
        }
        c.machine.insertFloppy(1, disk("software", FloppyType.F1200K, "vikna2.img"));
        c.type("b:\rcls\r");
        c.await("B:\\>", 10);
        c.type("vikna\r");
    }

    private static MemoryDisk disk(String property, String name) throws Exception { return disk(property, FloppyType.F360K, name); }

    private static MemoryDisk disk(String property, FloppyType type, String name) throws Exception {
        return new MemoryDisk(type.geometry(), Files.readAllBytes(Path.of(System.getProperty(property), name)), false);
    }

    private void keys(int... keys) {
        for (int key : keys) {
            c.press(key);
            c.run(6);
        }
    }

    private void see(String text) { c.await(text, 20); }

    private void gone(String text) {
        for (int i = 0; i < 400 && c.screen().contains(text); i++) {
            c.run(1);
        }
        assertFalse(c.screen().contains(text), c.screen());
    }

    /** Vikna and the Network floppy together are more than one floppy holds. */
    private static void makeRoom(Console c) {
        for (String name : new String[] {"mozaika.com", "vmozaika.com"}) {
            c.type("cls\rdel " + name + "\r");
            c.await("one file removed", 20);
            c.run(20);
        }
    }

    @Test
    void managesFiles() throws Exception {
        boot(VideoCard.MDA, true);
        see("Editor");
        see("Terminal");  // from PATH
        see("DOS prompt");
        see("10:30");
        assertTrue(c.screen().contains("Disk A:") && c.screen().contains("Disk B:"), c.screen());
        keys(RIGHT, ENTER);
        see("INSTALL.BAT");
        see("11 entries");
        assertTrue(c.screen().contains("B:\\"), c.screen());

        keys(F7);
        see("Name of the new folder?");
        c.type("GAMES\r");
        see("12 entries");
        c.type("r");
        c.run(10);
        see("README.TXT  ");
        see("14.05.1990");
        keys(F5);
        see("Copy to which");
        c.type("games\r");
        gone("Copying");
        c.run(20);
        keys(F5);
        see("Copy to which");
        c.type("readme.txt\r");
        see("That is the same file.");
        keys(ENTER);
        keys(F5);
        see("Copy to which");
        c.type("nowhere\\x\r");
        see("no such folder");
        keys(ENTER);
        keys(F5);
        see("Copy to which");
        c.type("games\r");
        see("Replace it?");
        c.type("n");
        c.run(20);
        c.type("g");
        keys(ENTER);
        see("B:\\GAMES");
        see("2 entries");
        c.type("r");
        c.run(5);
        keys(F6);
        see("rename to what");
        c.type("notes.txt\r");
        see("NOTES.TXT");
        gone("README.TXT");
        keys(F4);
        see("Line 1 ");  // the editor
        see("MidSoft Vikna 2.1");
        keys(ESC);
        see("2 entries");
        c.press(0x0E);  // Backspace
        see("12 entries");
        see("GAMES   ");
        keys(F8);
        see("Delete it for good?");
        c.type("y");
        see("not empty");
        c.type("n");
        c.run(20);
        keys(F5);
        see("Copy to which");
        c.type("games\\deep\r");
        see("cannot go into itself");
        keys(ENTER);
        keys(F2);  // a folder within the folder
        see("What should DOS do?");
        c.type("md games\\deep\r");
        see("Press any key");
        keys(ENTER);
        keys(F2);
        see("What should DOS do?");
        c.type("copy vikna.com games\\deep\r");
        see("Press any key");
        keys(ENTER);
        see("12 entries");
        keys(F5);  // and with what is in it
        see("Copy to which");
        c.type("more\r");
        c.await("13 entries", 60);
        c.type("m");
        keys(ENTER);
        see("NOTES.TXT");
        c.type("d");
        keys(ENTER);
        see("VIKNA.COM");
        c.press(0x0E);
        see("NOTES.TXT");
        c.press(0x0E);
        see("13 entries");
        keys(F8);
        see("Delete it for good?");
        c.type("y");
        see("not empty");
        c.type("y");
        c.await("12 entries", 60);
        c.type("i");  // marks two files and copies both
        keys(0x39, 0x39);
        keys(F5);
        see("Copy to which");
        c.type("games\r");
        gone("Copying");
        c.run(40);
        c.type("g");
        keys(ENTER);
        see("5 entries");
        keys(ESC);
        see("Editor");
    }

    @Test
    void startsPrograms() throws Exception {
        boot(VideoCard.MDA, true);
        see("Editor");
        c.type("dd");
        keys(ENTER);
        see("Type EXIT");
        c.type("ver\r");
        see("FreeCom");
        c.type("exit\r");
        see("Terminal");
        keys(F2);
        see("What should DOS do?");
        c.type("echo it works\r");
        see("it works");
        see("Press any key to return");
        keys(ENTER);
        see("Terminal");

        keys(HOME, RIGHT, ENTER);
        see("INSTALL.BAT");
        c.type("i");
        keys(F10, UP, UP, UP, ENTER);  // Add to desktop
        see("It is on the desktop now.");
        keys(ENTER, ESC);
        see("INSTALL");
        keys(END, ENTER);
        see("There is no FreeDOS on disk C:");
        keys(ENTER);
        see("Terminal");
        keys(ALT);
        c.machine.key(ALT);
        c.press(0x2D);
        c.machine.key(ALT | 0x80);
        see("This will end your Vikna session");
        c.type("y");
        see("B:\\>");
        c.type("cls\rtype vikna.ini\r");
        see("B:\\INSTALL.BAT");
        c.type("vikna\r");
        see("Version 2.1");  // the first picture
        see("F10 Menu");
        see("INSTALL");
        keys(END, 0x53);
        see("Take it off");
        c.type("y");
        gone("INSTALL");
        see("Terminal");
        keys(F9);
        see("Terminal");
    }

    /** The shell is only a shell: programs come on their own floppies. */
    @Test
    void needsProgramsFromOtherFloppies() throws Exception {
        boot(VideoCard.MDA, false);
        see("Terminal");
        assertFalse(c.screen().contains("Editor") || c.screen().contains("Exchange"), c.screen());
        keys(RIGHT, ENTER);
        see("README.TXT");
        c.type("r");
        keys(ENTER);
        see("Office");
        keys(ENTER, ESC);
        see("DOS prompt");
        c.machine.insertFloppy(1, disk("software", "pbx.img"));
        keys(F2);
        see("What should DOS do?");
        c.type("copy b:pbx.com a:\r");
        see("Press any key to return");
        keys(ENTER);
        see("Exchange");
        c.machine.insertFloppy(1, disk("software", "operator.img"));
        keys(F2);
        see("What should DOS do?");
        c.type("copy b:msc.com a:\r");
        see("Press any key to return");
        keys(ENTER);
        see("Mobile net");
    }

    /** The driver of the network card stays in memory, so Vikna leaves, lets DOS load it and comes back. */
    @Test
    void startsTheNetwork() throws Exception {
        c = new Console(new Machine(new Machine.Config(Processor.I80286, Machine.AT_SPEED, 640, VideoCard.MDA, List.of(FloppyType.F360K, FloppyType.F1200K),
                List.of(), List.of(IoPort.COM1, IoPort.NET_FIRST), new byte[128], () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
        c.machine.setNetworkAddress(IoPort.NET_FIRST, new byte[] {0, 0, 0x1B, 1, 2, 3});
        c.machine.setNetworkCable(IoPort.NET_FIRST, true);
        c.machine.insertFloppy(0, disk("freedos.image", ""));
        c.machine.insertFloppy(1, disk("software", FloppyType.F1200K, "vikna2.img"));
        c.await("Press any key", 60);
        c.press(ESC);
        c.await("A:\\>", 30);
        c.type("copy b:vikna.com a:\r");
        c.await("=>> a:vikna.com\nA:", 30);
        c.run(60);
        c.machine.insertFloppy(1, disk("software", "net.img"));
        c.type("b:\r");
        makeRoom(c);
        c.type("cls\rcopy a:vikna.com\r");
        c.await("=>> .\\vikna.com\nB:", 60);
        c.run(60);
        c.type("cls\rvikna\r");
        see("Network");
        keys(HOME, END, ENTER);  // the last picture opens the menu
        see("Start network");
        keys(DOWN, ENTER);
        see("The network is not running");
        keys(ENTER);
        keys(HOME, END, ENTER, ENTER);
        see("Number of this computer");
        c.type("255\r");
        see("from 1 to 254");
        keys(ENTER);
        keys(HOME, END, ENTER, ENTER);
        see("Number of this computer");
        c.type("2.254\r");
        c.await("IPADDR 192.168.2.254", 60);
        see("DOS prompt");
        keys(HOME, END, ENTER, ENTER);
        see("running already");
        keys(ENTER);
        keys(HOME, END, ENTER, UP, UP, UP, ENTER);  // "Test the network"
        see("Which computer");
        c.type("9\r");
        c.await("192.168.2.9", 60);
        c.await("Nobody has this address here", 60);
        c.await("Press any key to return", 60);
        keys(ENTER);
        see("DOS prompt");
        keys(HOME, END, ENTER, DOWN, ENTER);
        c.await("to end the server", 60);
    }

    /** NET says it in DOS, but Vikna comes back at once and covers it, so it has to say it, too. */
    @Test
    void networkNeedsACard() throws Exception {
        c = new Console(new Machine(new Machine.Config(Processor.I80286, Machine.AT_SPEED, 640, VideoCard.MDA, List.of(FloppyType.F360K, FloppyType.F1200K),
                List.of(), List.of(IoPort.COM1), new byte[128], () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
        c.machine.insertFloppy(0, disk("freedos.image", ""));
        c.machine.insertFloppy(1, disk("software", FloppyType.F1200K, "vikna2.img"));
        c.await("Press any key", 60);
        c.press(ESC);
        c.await("A:\\>", 30);
        c.type("copy b:vikna.com a:\r");
        c.await("=>> a:vikna.com\nA:", 30);
        c.run(60);
        c.machine.insertFloppy(1, disk("software", "net.img"));
        c.type("b:\rcls\rnet 5\r");
        c.await("There is no network card, and no radio modem", 60);
        c.run(20);
        makeRoom(c);
        c.type("cls\rcopy a:vikna.com\r");
        c.await("=>> .\\vikna.com\nB:", 60);
        c.run(60);
        c.type("cls\rvikna\r");
        see("DOS prompt");
        keys(HOME, END, ENTER, ENTER);
        see("There is no network card in this computer");
        keys(ENTER);
        see("DOS prompt");
    }

    /** The picture is right, and a computer that only shows it costs next to nothing. */
    @Test
    void drawsPictures() throws Exception {
        boot(VideoCard.CGA, true);
        for (int i = 0; i < 400 && !c.machine.frame().isGraphics(); i++) {
            c.run(1);
        }
        c.run(120);
        int white = shot("vikna_desktop");
        assertTrue(white > 640 * 200 / 3, "white pixels: " + white);
        long before = c.executed;
        c.run(100);
        assertTrue(c.executed - before < 100 * Machine.AT_SPEED / 20 / 4, "instructions while idle: " + (c.executed - before));
        keys(RIGHT, ENTER);
        c.run(60);
        shot("vikna_folder");
        keys(F10);
        c.run(20);
        shot("vikna_menu");
        keys(ESC, F8);
        c.run(20);
        shot("vikna_question");
    }

    @Test
    void otherComputersNeedOtherShells() throws Exception {
        start(Processor.I8086, VideoCard.CGA, FloppyType.F1200K, "vikna2.img");
        see("Otaman Commander");
        see("B:\\>");
        start(Processor.I80286, VideoCard.VGA, FloppyType.F1440K, "vikna3.img");
        see("needs a 386");
        start(Processor.I80386, VideoCard.EGA, FloppyType.F1440K, "vikna3.img");
        see("needs a VGA card");
        c.type("cls\rmouse\r");
        see("there is no mouse");
    }

    /** A 286 with a mouse at COM1. */
    @Test
    void worksWithAMouseInColour() throws Exception {
        start(Processor.I80286, VideoCard.EGA, FloppyType.F1200K, "vikna2.img", "mouse");
        see("found one at a COM port");
        c.type("mouse\r");
        see("running already");
        c.type("vikna\r");
        draws("Version 2.1");
        c.run(10);
        VgaTest.shot(c.machine.frame(), "vikna2_splash");
        draws("F10 Menu");
        draws("Disk B:");
        VgaTest.shot(c.machine.frame(), "vikna2_desktop");
        c.run(20);
        long before = c.executed;
        c.run(100);
        assertTrue(c.executed - before < 100 * Machine.AT_SPEED / 20 / 4, "instructions while idle: " + (c.executed - before));
        useTheMouse("vikna2");
    }

    /** A 386 with a PS/2 mouse. */
    @Test
    void hasProgramManager() throws Exception {
        start(Processor.I80386, VideoCard.VGA, FloppyType.F1440K, "vikna3.img", "mouse");
        see("PS/2 port");
        c.type("vikna\r");
        draws("Version 3.1");
        c.run(10);
        VgaTest.shot(c.machine.frame(), "vikna3_splash");
        draws("Program Manager");
        draws("Disk B:");
        c.run(20);
        VgaTest.shot(c.machine.frame(), "vikna3_desktop");
        useTheMouse("vikna3");
    }

    private void useTheMouse(String name) throws Exception {
        click("Disk B:");
        click("Disk B:");
        draws("README.TXT");
        click("README.TXT");
        draws("14.05.1990");
        VgaTest.shot(c.machine.frame(), name + "_folder");
        click(" File ");
        draws("New folder...");
        VgaTest.shot(c.machine.frame(), name + "_menu");
        click(" Help ");
        draws("About Vikna");
        click("About Vikna");
        draws("The source is on the floppy");
        VgaTest.shot(c.machine.frame(), name + "_about");
        click("The source is on");
        hides("The source is on the floppy");
        click(" File ");
        draws("New folder...");
        click("free");  // beside the menu
        hides("New folder...");
        click(" File ");
        draws("New folder...");
        click("New folder...");
        draws("Name of the new folder?");
        c.type("games");
        VgaTest.shot(c.machine.frame(), name + "_question");
        click("OK (Enter)");
        draws("GAMES");
        click("GAMES");
        pressKey(F8);
        draws("Delete it for good?");
        click("Yes (Y)");
        hides("GAMES");
        point(77 * 8 - 4, frameRow(1));
        press();
        draws("DOS prompt");
        point(638, 5);  // at the edge
        c.run(5);
        VgaTest.shot(c.machine.frame(), name + "_edge");
        point(600, 300);
        c.run(5);
        assertTrue(picture().contains("Disk B:"), picture());
    }

    /** The Entertainment Pack, with the icons it brings to the desktop. */
    @Test
    void playsInColour() throws Exception { play(Processor.I80286, VideoCard.EGA, FloppyType.F1200K, "vikna2.img", "fun.img", "fun2"); }

    @Test
    void playsOnA386() throws Exception { play(Processor.I80386, VideoCard.VGA, FloppyType.F1440K, "vikna3.img", "fun_720.img", "fun3"); }

    private void play(Processor processor, VideoCard card, FloppyType drive, String vikna, String fun, String name) throws Exception {
        start(processor, card, drive, vikna, "mouse");
        c.await("ouse", 20);
        c.run(20);
        c.type("copy vikna.com a:\r");
        c.await("=>> a:vikna.com\nB:", 60);  // the floppy stays in until all of it is read
        c.machine.insertFloppy(1, disk("software", fun.contains("720") ? FloppyType.F720K : drive, fun));
        c.type("set path=b:\\\r");
        c.run(20);
        c.type("a:vikna\r");
        draws("Notepad");
        c.run(20);
        VgaTest.shot(c.machine.frame(), name + "_desktop");
        open("Clock");
        draws("10:3");
        c.run(20);
        VgaTest.shot(c.machine.frame(), name + "_clock");
        keys(ESC);

        open("Calculator");
        draws(" 7 ");
        calculate("1.25*8=", " 10 ");
        calculate("0.1+0.2=", " 0.3 ");
        calculate("7-9.5=", " -2.5 ");
        calculate("22/7=", " 3.1428 ");
        calculate("123456789*1000=", " 123456789000 ");
        calculate("5/0=", " Error ");
        calculate("12\b3+4", " 4 ");
        click(" = ");
        draws(" 17 ");
        VgaTest.shot(c.machine.frame(), name + "_calculator");
        keys(ESC);

        open("Solitaire");
        draws("Click a pile");
        VgaTest.shot(c.machine.frame(), name + "_solitaire");
        for (int i = 0; i < 120; i++) {  // whatever can go somewhere
            c.type(" 0\r0" + (1 + i % 7));
            c.type((1 + i % 7) + "\r" + (1 + i % 7) + (1 + i / 7 % 7));
            c.run(2);
        }
        c.run(20);
        VgaTest.shot(c.machine.frame(), name + "_solitaire_later");
        draws("Solitaire");
        keys(ESC);

        open("Minesweeper");
        draws("Mines 10");
        c.type("\r");
        c.run(10);
        assertFalse(picture().contains("Boom"), picture());
        keys(RIGHT);
        c.type("f");
        c.run(20);
        VgaTest.shot(c.machine.frame(), name + "_minesweeper");
        for (int y = 0; y < 9 && !picture().contains("Boom"); y++) {
            for (int x = 0; x < 9; x++) {
                c.type("\r");
                keys(x < 8 ? y % 2 == 0 ? RIGHT : LEFT : DOWN);
            }
        }
        draws("Boom");
        VgaTest.shot(c.machine.frame(), name + "_minesweeper_lost");
        keys(F2, 0x3D);
        draws("Mines 40");
        keys(ESC);

        open("Notepad");
        draws("(untitled)");
        c.type("Hello, Vikna!\rSecond line");
        draws("Second line");
        click("Hello");
        c.type("Well. ");
        draws("HeWell. llo");
        click(" Save ");
        draws("Save as:");
        c.type("note.txt\r");
        draws("Saved.");
        VgaTest.shot(c.machine.frame(), name + "_notepad");
        click(" Open ");
        draws("Open which file?");
        c.type("install.bat\r");
        draws("COMMAND.COM");
        keys(ESC);
        draws("Disk A:");

        open("Paintbrush");
        draws("Pencil");
        int bottom = frameHeight() == 480 ? 336 : 320;
        drag(150, 100, 210, 140);
        click("Box");
        drag(200, 120, 330, 200);
        click("Line");
        drag(180, 200, 320, 90);
        point((12 + 3 + 7 + 2 * 12) * 8 + 4, bottom);
        press();
        click("Fill");
        point(210, 190);
        press();
        c.run(100);
        click("Brush");
        drag(400, 100, 430, 180);
        point(20, 330);  // the arrow out of the way
        c.run(5);
        int[] painted = canvas();
        VgaTest.shot(c.machine.frame(), name + "_paintbrush");
        keys(ESC);
        draws("Save the picture");
        c.type("y");
        draws("Save it as?");
        c.type("house\r");
        draws("Disk A:");
        c.run(30);
        click("Disk B:");
        press();
        draws("HOUSE.BMP");
        click("HOUSE.BMP");
        press();
        draws("HOUSE.BMP");
        draws("Pencil");
        c.run(200);
        VgaTest.shot(c.machine.frame(), name + "_paintbrush_again");
        click("Undo");
        click("Undo");
        point(20, 330);
        c.run(20);
        assertArrayEquals(painted, canvas());
        prints(name);
        keys(ESC);
        c.run(20);
        VgaTest.shot(c.machine.frame(), name + "_end");
    }

    /** What Paintbrush prints has the same dots as its screen. */
    private void prints(String name) {
        PrinterLink printer = new PrinterLink();
        printer.set(true, true);
        c.machine.connect(IoPort.LPT_FIRST, printer);
        PrintedPage page = new PrintedPage();
        page.setColourRibbon(true);
        int[] canvas = canvas();
        click(" Print ");
        draws("colour ribbon");
        c.type("y");
        PrintedPage.Action last = PrintedPage.Action.NOTHING;
        for (int i = 0; i < 6000 && last != PrintedPage.Action.PAGE; i++) {
            for (int next = printer.poll(); next >= 0 && last != PrintedPage.Action.PAGE; next = printer.poll()) {
                last = page.accept(next);
            }
            c.run(1);
        }
        assertEquals(PrintedPage.Action.PAGE, last, picture());
        byte[] printed = page.picture();
        int ink = 0, wrong = 0;
        java.awt.image.BufferedImage shot = new java.awt.image.BufferedImage(400, 224, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < canvas.length; i++) {
            int dot = printed[(i / 400 * PrintedPage.WIDTH + i % 400) / 2] >> (i % 2 == 0 ? 4 : 0) & 7;
            boolean white = (canvas[i] & 0xFFFFFF) == 0xFFFFFF;
            wrong += white && dot != 0 ? 1 : 0;
            ink += dot != 0 ? 1 : 0;
            shot.setRGB(i % 400, i / 400, (dot & 2) != 0 ? 0 : 0xFF0000 | ((dot & 1) != 0 ? 0 : 0xFF00) | ((dot & 4) != 0 ? 0 : 0xFF));
        }
        try {
            javax.imageio.ImageIO.write(shot, "png", new java.io.File("build/screens/" + name + "_printed.png"));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        assertEquals(0, wrong, "ink on white");
        assertTrue(ink > 2000, "dots: " + ink);
        draws("Pencil");
    }

    private void open(String program) throws Exception {
        click(program);
        press();
    }

    private void calculate(String sum, String result) {
        c.type("c" + sum);
        draws(result);
    }

    private int[] canvas() {
        ScreenFrame frame = c.machine.frame();
        int[] pixels = new int[frame.width() * frame.height()];
        ScreenRenderer.render(frame, true, pixels);
        int[] canvas = new int[400 * 224];
        int top = frame.height() == 480 ? 6 * 16 : 4 * 14;
        for (int y = 0; y < 224; y++) {
            System.arraycopy(pixels, (top + y) * 640 + 15 * 8, canvas, y * 400, 400);
        }
        return canvas;
    }

    private int frameHeight() { return c.machine.frame().height(); }

    private void drag(int fromX, int fromY, int toX, int toY) {
        point(fromX, fromY);
        move(0, 0, 1);
        c.run(5);
        for (int i = 0; i < 10; i++) {
            move((toX - fromX) / 10, (toY - fromY) / 10, 1);
            c.run(2);
        }
        move(0, 0, 0);
        c.run(5);
        mouseX = -1;
    }

    private void pressKey(int key) { keys(key); }

    // ---- The mouse ----

    private boolean serial;
    private int lines, mouseX, mouseY;

    private void start(Processor processor, VideoCard card, FloppyType drive, String floppy, String... commands) throws Exception {
        serial = processor == Processor.I80286;
        lines = 0;
        c = new Console(new Machine(new Machine.Config(processor, processor == Processor.I8086 ? Machine.XT_SPEED
                : processor == Processor.I80286 ? Machine.AT_SPEED : Machine.SPEED_386, 640, card, List.of(FloppyType.F360K, drive),
                List.of(), List.of(IoPort.COM1, IoPort.LPT_FIRST), new byte[128], () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15)))) {
            @Override
            void run(int count) {
                for (int i = 0; i < count; i++) {
                    super.run(1);
                    speak();
                }
            }
        };
        c.machine.setMouse(processor == Processor.I80386 && commands.length > 0);
        c.machine.insertFloppy(0, disk("freedos.image", ""));
        c.machine.insertFloppy(1, disk("software", drive, floppy));
        c.await("Press any key", 60);
        c.press(ESC);
        c.await("A:\\>", 30);
        c.type("b:\rcls\r");
        c.await("B:\\>", 10);
        c.type((commands.length > 0 ? commands[0] : "vikna") + "\r");
    }

    /** A Microsoft mouse says M when it gets current. */
    private void speak() {
        for (SerialEvent event : c.machine.takeSerial(IoPort.COM1)) {
            if (event.kind() == SerialEvent.Kind.LINES) {
                if (serial && (event.value() & SerialEvent.RTS) != 0 && (lines & SerialEvent.RTS) == 0) {
                    c.machine.receiveSerial(IoPort.COM1, List.of(SerialEvent.data(0, 'M', 96, 2)));
                }
                lines = event.value();
            }
        }
    }

    private void move(int x, int y, int buttons) {
        if (!serial) {
            c.machine.moveMouse(x, y, buttons);
        } else {
            c.machine.receiveSerial(IoPort.COM1, List.of(
                    SerialEvent.data(0, 0x40 | (buttons & 1) << 5 | (buttons & 2) << 3 | (y & 0xC0) >> 4 | (x & 0xC0) >> 6, 96, 2),
                    SerialEvent.data(10000, x & 0x3F, 96, 2), SerialEvent.data(20000, y & 0x3F, 96, 2)));
        }
        c.run(2);
    }

    /** Goes to the corner first, so that the place is known. */
    private void point(int x, int y) {
        for (int i = 0; i < 8; i++) {
            move(-100, -100, 0);
        }
        for (mouseX = mouseY = 0; mouseX < x || mouseY < y; ) {
            int right = Math.min(100, x - mouseX), down = Math.min(100, y - mouseY);
            move(right, down, 0);
            mouseX += right;
            mouseY += down;
        }
    }

    private void press() {
        move(0, 0, 1);
        move(0, 0, 0);
    }

    private int letterHeight() { return c.machine.frame().height() == 480 ? 16 : 14; }

    private int frameRow(int row) { return (row + 1) * letterHeight() - 2; }  // the arrow hides what is below it

    private void click(String text) {
        draws(text);
        String[] rows = picture().split("\n");
        for (int row = 0; row < rows.length; row++) {
            int column = rows[row].indexOf(text);
            if (column >= 0) {
                int x = (column + text.length() / 2) * 8 + 4, y = frameRow(row);
                if (x != mouseX || y != mouseY) {
                    point(x, y);
                }
                press();
                c.run(2);
                return;
            }
        }
    }

    // ---- Reading the picture ----

    private void draws(String text) {
        for (int i = 0; i < 400 && !picture().contains(text); i++) {
            c.run(1);
        }
        assertTrue(picture().contains(text), text + " is not in the picture:\n" + picture());
    }

    private void hides(String text) {
        for (int i = 0; i < 400 && picture().contains(text); i++) {
            c.run(1);
        }
        assertFalse(picture().contains(text), picture());
    }

    /** The text of a picture, whatever its colours. The lines around buttons and the arrow do not matter much. */
    private String picture() { return picture(c.machine.frame()); }

    static String picture(ScreenFrame frame) {
        if (!frame.isGraphics() || !frame.isValid() || frame.isBlank()) {
            return "";
        }
        int width = frame.width(), height = frame.height() == 480 ? 16 : 14;
        int[] pixels = new int[width * frame.height()];
        ScreenRenderer.render(frame, true, pixels);
        byte[] font = font(height);
        StringBuilder text = new StringBuilder();
        for (int row = 0; row < frame.height() / height; row++) {
            for (int column = 0; column < 80; column++) {
                int best = ' ', least = 13;
                int paper = pixels[(row * height + 1) * width + column * 8 + 6];
                for (int letter = 32; letter < 127; letter++) {
                    int wrong = 0;
                    for (int y = 1; y < height - 1 && wrong < least; y++) {
                        int seen = 0;
                        for (int x = 1; x < 7; x++) {
                            seen |= pixels[(row * height + y) * width + column * 8 + x] != paper ? 0x80 >> x : 0;
                        }
                        wrong += Integer.bitCount(seen ^ font[letter * height + y] & 0x7E);
                    }
                    if (wrong < least) {
                        least = wrong;
                        best = letter;
                    }
                }
                text.append((char) best);
            }
            text.append('\n');
        }
        return text.toString();
    }

    private static byte[] font(int height) {
        try (var in = Machine.class.getResourceAsStream("font_8x" + height + ".bin")) {
            return in.readAllBytes();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private int shot(String name) throws Exception {
        ScreenFrame frame = c.machine.frame();
        int[] pixels = new int[frame.width() * frame.height()];
        ScreenRenderer.render(frame, true, pixels);
        BufferedImage image = new BufferedImage(640, 400, BufferedImage.TYPE_INT_RGB);
        int white = 0;
        for (int y = 0; y < 400; y++) {
            for (int x = 0; x < 640; x++) {
                int colour = pixels[y / 2 * 640 + x];
                image.setRGB(x, y, colour);
                white += (y & 1) == 0 && colour == 0xFFFFFFFF ? 1 : 0;
            }
        }
        Path folder = Files.createDirectories(Path.of("build/screens"));
        ImageIO.write(image, "png", folder.resolve(name + ".png").toFile());
        return white;
    }
}
