package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** The graphical shell. Most of it is tested on a green screen, where the text can be read back. */
class ViknaTest {
    private static final int ESC = 0x01, ENTER = 0x1C, LEFT = 0x4B, RIGHT = 0x4D, UP = 0x48, DOWN = 0x50, HOME = 0x47, END = 0x4F,
            F2 = 0x3C, F4 = 0x3E, F5 = 0x3F, F6 = 0x40, F7 = 0x41, F8 = 0x42, F9 = 0x43, F10 = 0x44, ALT = 0x38;

    private Console c;

    /** @param office whether the editor has been copied from the Office floppy */
    private void boot(VideoCard card, boolean office) throws Exception {
        c = new Console(new Machine(new Machine.Config(Machine.XT_SPEED, 256, card, List.of(FloppyType.F360K, FloppyType.F360K),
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
        c.machine.insertFloppy(1, disk("software", "vikna.img"));
        c.type("b:\rcls\r");
        c.await("B:\\>", 10);
        c.type("vikna\r");
    }

    private static MemoryDisk disk(String property, String name) throws Exception {
        return new MemoryDisk(FloppyType.F360K.geometry(), Files.readAllBytes(Path.of(System.getProperty(property), name)), false);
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
        see("6 entries");
        assertTrue(c.screen().contains("B:\\"), c.screen());

        keys(F7);
        see("Name of the new folder?");
        c.type("GAMES\r");
        see("7 entries");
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
        see("MidSoft Vikna 1.0");
        keys(ESC);
        see("2 entries");
        c.press(0x0E);  // Backspace
        see("7 entries");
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
        see("7 entries");
        keys(F5);  // and with what is in it
        see("Copy to which");
        c.type("more\r");
        c.await("8 entries", 60);
        c.type("m");
        keys(ENTER);
        see("NOTES.TXT");
        c.type("d");
        keys(ENTER);
        see("VIKNA.COM");
        c.press(0x0E);
        see("NOTES.TXT");
        c.press(0x0E);
        see("8 entries");
        keys(F8);
        see("Delete it for good?");
        c.type("y");
        see("not empty");
        c.type("y");
        c.await("7 entries", 60);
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
        see("Leave Vikna");
        c.type("y");
        see("B:\\>");
        c.type("cls\rtype vikna.ini\r");
        see("B:\\INSTALL.BAT");
        c.type("vikna\r");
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
        c = new Console(new Machine(new Machine.Config(Machine.XT_SPEED, 640, VideoCard.MDA, List.of(FloppyType.F360K, FloppyType.F360K),
                List.of(), List.of(IoPort.COM1, IoPort.NET_FIRST), new byte[128], () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
        c.machine.setNetworkAddress(IoPort.NET_FIRST, new byte[] {0, 0, 0x1B, 1, 2, 3});
        c.machine.setNetworkCable(IoPort.NET_FIRST, true);
        c.machine.insertFloppy(0, disk("freedos.image", ""));
        c.machine.insertFloppy(1, disk("software", "vikna.img"));
        c.await("Press any key", 60);
        c.press(ESC);
        c.await("A:\\>", 30);
        c.type("copy b:vikna.com a:\r");
        c.await("=>> a:vikna.com\nA:", 30);
        c.run(60);
        c.machine.insertFloppy(1, disk("software", "net.img"));
        c.type("b:\rcopy a:vikna.com\r");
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
        see("No two in the network");
        c.type("255\r");
        see("from 1 to 254");
        keys(ENTER);
        keys(HOME, END, ENTER, ENTER);
        see("No two in the network");
        c.type("254\r");
        c.await("IPADDR 192.168.1.254", 60);
        see("DOS prompt");
        keys(HOME, END, ENTER, ENTER);
        see("running already");
        keys(ENTER);
        keys(HOME, END, ENTER, UP, UP, ENTER);  // "Does it answer?"
        see("Which computer");
        c.type("9\r");
        c.await("Sending ICMP packets to 192.168.1.9", 60);
        c.await("Press any key to return", 60);
        keys(ENTER);
        see("DOS prompt");
        keys(HOME, END, ENTER, DOWN, ENTER);
        c.await("to end the server", 60);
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
        assertTrue(c.executed - before < 100 * Machine.XT_SPEED / 20 / 4, "instructions while idle: " + (c.executed - before));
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
