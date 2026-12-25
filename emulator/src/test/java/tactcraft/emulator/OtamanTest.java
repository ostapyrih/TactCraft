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

/** The shell with two folders, on a computer without a hard disk. */
class OtamanTest {
    private static final int ESC = 0x01, ENTER = 0x1C, TAB = 0x0F, BACKSPACE = 0x0E, INS = 0x52, UP = 0x48, DOWN = 0x50, HOME = 0x47,
            F1 = 0x3B, F2 = 0x3C, F3 = 0x3D, F4 = 0x3E, F5 = 0x3F, F6 = 0x40, F7 = 0x41, F8 = 0x42, F9 = 0x43, F10 = 0x44, ALT = 0x38;

    private Console c;

    private void boot(VideoCard card) throws Exception {
        c = new Console(new Machine(new Machine.Config(Machine.XT_SPEED, 256, card, List.of(FloppyType.F360K, FloppyType.F360K),
                List.of(), List.of(IoPort.COM1), new byte[128], () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
        c.machine.insertFloppy(0, disk("freedos.image", ""));
        c.machine.insertFloppy(1, disk("software", "otaman.img"));
        c.await("Press any key", 60);
        c.press(ESC);
        c.await("A:\\>", 30);
        c.type("b:\rcls\r");
        c.await("B:\\>", 10);
        c.type("oc\r");
        c.await("10Quit", 30);
        c.run(20);
    }

    private static MemoryDisk disk(String property, String name) throws Exception {
        return new MemoryDisk(FloppyType.F360K.geometry(), Files.readAllBytes(Path.of(System.getProperty(property), name)), false);
    }

    private void keys(int... keys) {
        for (int key : keys) {
            c.press(key);
            c.run(8);
        }
    }

    private void alt(int key) {
        c.machine.key(ALT);
        c.press(key);
        c.machine.key(ALT | 0x80);
        c.run(8);
    }

    private void see(String text) { c.await(text, 20); }

    /** Waits until the text is so many times on the screen. */
    private void see(String text, int times) {
        for (int i = 0; i < 600 && times(text) != times; i++) {
            c.run(1);
        }
        assertTrue(times(text) == times, text + " is there " + times(text) + " times:\n" + c.screen());
    }

    private int times(String text) { return c.screen().split(java.util.regex.Pattern.quote(text), -1).length - 1; }

    @Test
    void managesFilesOnTwoSides() throws Exception {
        boot(VideoCard.CGA);
        see("README.TXT", 2);
        shot("otaman");
        keys(F7);
        see("Name of the new folder?");
        c.type("GAMES\r");
        see("GAMES", 2);
        keys(HOME, ENTER);  // into the folder, and back to it
        see("B:\\GAMES>");
        see("UP-DIR", 1);
        keys(BACKSPACE);
        see("UP-DIR", 0);
        keys(ENTER);
        see("UP-DIR", 1);
        keys(TAB);
        see("B:\\>");
        alt(0x13);  // Alt+R
        keys(F5);
        see("Copy to which");
        see("B:\\GAMES#");
        keys(ENTER);
        see("README.TXT", 2);
        shot("otaman_copied");
        keys(TAB);
        see("B:\\GAMES>");
        alt(0x13);
        keys(F6);
        see("rename to what");
        c.type("notes.txt\r");  // replaces the suggestion
        see("NOTES.TXT", 1);
        keys(F3);
        see("Otaman Commander 1.0, two folders");
        keys(ESC);
        for (int i = 0; i < 6 && !c.screen().contains("10Quit"); i++) {
            keys(ENTER);
            c.run(40);
        }
        see("10Quit");
        keys(F4);
        see("Otaman needs EDIT.COM");
        keys(ENTER, F8);
        see("Delete it for good?");
        c.type("y");
        see("NOTES.TXT", 0);

        keys(TAB, HOME, DOWN, INS, INS);  // two files, marked
        see("2 marked");
        keys(F5);
        see("Copy to which");
        keys(ENTER);
        see("OC.ASM", 2);
        see("3 entries");
        keys(BACKSPACE);
        see("UP-DIR", 1);
    }

    @Test
    void givesCommandsToDos() throws Exception {
        boot(VideoCard.MDA);
        see("README.TXT", 2);
        c.type("echo it works\r");
        see("it works");
        see("Press any key to return to Otaman");
        keys(ENTER);
        see("README.TXT", 2);
        c.type("md deep\r");
        see("Press any key to return");
        keys(ENTER);
        see("DEEP", 2);
        c.type("cd deep\r");
        see("Press any key to return");
        keys(ENTER);
        see("B:\\DEEP>");
        see("README.TXT", 1);
        c.type("xyz");
        see("DEEP>xyz");
        keys(ESC);
        see("DEEP>xyz", 0);

        alt(0x3C);  // Alt+F2
        see("Which drive");
        c.type("a\r");
        see("A:\\");
        see("B:\\DEEP>");
        c.machine.insertFloppy(0, null);
        alt(0x3B);
        see("Which drive");
        c.type("a\r");
        see("Is there a disk");
        keys(ENTER);
        see("B:\\DEEP>");
        c.machine.insertFloppy(0, disk("freedos.image", ""));

        keys(F2);
        see("Terminal");
        see("Network...");
        shot("otaman_menu");
        keys(UP, ENTER);
        see("Start network...");
        keys(ENTER);
        see("needs the Network floppy");
        keys(ENTER);
        keys(F2, ENTER);
        see("TERM");
        keys(ESC);
        c.run(40);
        keys(ESC);
        see("B:\\DEEP>");
        keys(F9);
        see("Copy a floppy");
        keys(ESC, F1);
        see("the other side");
        keys(ESC, F10);
        see("Leave Otaman");
        c.type("y");
        see("B:\\DEEP>");
        assertFalse(c.screen().contains("10Quit"), c.screen());
    }

    private void shot(String name) throws Exception {
        ScreenFrame frame = c.machine.frame();
        int[] pixels = new int[frame.width() * frame.height()];
        ScreenRenderer.render(frame, true, pixels);
        BufferedImage image = new BufferedImage(frame.width(), frame.height(), BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, frame.width(), frame.height(), pixels, 0, frame.width());
        Path folder = Files.createDirectories(Path.of("build/screens"));
        ImageIO.write(image, "png", folder.resolve(name + ".png").toFile());
    }
}
