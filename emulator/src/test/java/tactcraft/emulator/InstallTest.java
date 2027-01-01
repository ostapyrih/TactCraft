package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** INSTALL of the floppies that have a program both for DOS and for Vikna. */
class InstallTest {
    private static final Path SOFTWARE = Path.of(System.getProperty("software"));

    private static MemoryDisk floppy(FloppyType type, String name) throws Exception {
        return new MemoryDisk(type.geometry(), Files.readAllBytes(SOFTWARE.resolve(name)), true);
    }

    private static void command(Console c, String text, String answer) {
        c.type("cls\r");
        c.run(6);
        c.type(text + "\r");
        c.await(answer, 90);
        c.run(20);
    }

    @Test
    void installsProgramsForDosAndVikna() throws Exception {
        byte[] image = Files.readAllBytes(SOFTWARE.resolve("../freedos/palmtop.img"));
        MemoryDisk hard = new MemoryDisk(DiskGeometry.PALMTOP_2MB, Arrays.copyOf(image, 122 * 2 * 17 * 512), false);
        Console c = new Console(new Machine(new Machine.Config(Processor.I80286, Machine.AT_SPEED, 640, VideoCard.MDA,
                List.of(FloppyType.F1200K, FloppyType.F720K), List.of(hard), List.of(IoPort.COM1), new byte[128],
                () -> LocalDateTime.of(1992, 12, 24, 10, 30, 15))));
        c.await("C:\\>", 90);
        c.machine.insertFloppy(0, floppy(FloppyType.F1200K, "vikna2.img"));
        command(c, "copy /y a:\\vikna.com c:\\freedos", "=>>");
        c.await("vikna.com\nC:", 60);  // the floppy stays in until all of it is read

        c.machine.insertFloppy(0, floppy(FloppyType.F360K, "pbx.img"));
        command(c, "a:install", "Go to the drive");
        command(c, "a:", "A:\\>");
        command(c, "install", "Installed in C:\\FREEDOS");
        assertTrue(c.screen().contains("VPBX with windows"), c.screen());
        c.machine.insertFloppy(0, floppy(FloppyType.F360K, "operator.img"));
        command(c, "install", "Installed in C:\\FREEDOS");
        c.machine.insertFloppy(1, floppy(FloppyType.F720K, "comm_720.img"));
        command(c, "b:", "B:\\>");
        command(c, "install", "Installed in C:\\FREEDOS");

        // A greeting of one's own stays
        c.machine.insertFloppy(1, floppy(FloppyType.F720K, "bbs_720.img"));
        command(c, "install", "Installed in C:\\FREEDOS");
        command(c, "echo my own greeting > c:\\freedos\\bbs.txt", "B:\\>");
        command(c, "install", "Installed in C:\\FREEDOS");
        command(c, "type c:\\freedos\\bbs.txt", "my own greeting");
        // Who has a BBS in a directory of its own, as the wiki used to say, gets the new version there
        command(c, "md c:\\bbs", "B:\\>");
        command(c, "copy bbs.com c:\\bbs", "=>>");
        command(c, "install", "Installed in C:\\BBS");
        command(c, "dir c:\\bbs", "VBBS");

        command(c, "c:", "C:\\>");
        c.machine.insertFloppy(0, null);
        c.machine.insertFloppy(1, null);
        command(c, "vikna", "Exchange");
        for (String icon : new String[] {"Modem calls", "BBS", "Mobile net"}) {
            c.await(icon, 20);
        }
    }

    /** The FreeDOS floppy in a computer that has been used: E twice makes a fresh start. */
    @Test
    void freedosErasesTheDisk() throws Exception {
        byte[] image = Files.readAllBytes(SOFTWARE.resolve("../freedos/palmtop.img"));
        MemoryDisk hard = new MemoryDisk(DiskGeometry.PALMTOP_2MB, Arrays.copyOf(image, 122 * 2 * 17 * 512), false);
        Console c = new Console(new Machine(new Machine.Config(Processor.I80286, Machine.AT_SPEED, 640, VideoCard.MDA,
                List.of(FloppyType.F360K), List.of(hard), List.of(IoPort.COM1), new byte[128],
                () -> LocalDateTime.of(1992, 12, 24, 10, 30, 15))));
        c.await("C:\\>", 90);
        command(c, "echo old> c:\\mine.txt", "C:\\>");
        command(c, "dir c:", "MINE     TXT");
        c.machine.insertFloppy(0, new MemoryDisk(FloppyType.F360K.geometry(), Files.readAllBytes(SOFTWARE.resolve("../freedos/fdsetup.img")), true));
        c.machine.reset();
        c.await("Your choice:", 60);
        c.run(10);
        c.type("e");
        c.await("Enter to go back.\nYour choice:", 20);
        c.run(10);
        c.type("e");
        c.await("Press any key to restart", 300);
        c.machine.insertFloppy(0, null);
        c.press(0x1C);
        c.await("TactBIOS", 20);
        c.await("C:\\>", 60);
        command(c, "dir c:", "bytes free");
        assertFalse(c.screen().contains("MINE"), c.screen());
        command(c, "dir c:\\freedos", "bytes free");
        assertFalse(c.screen().toUpperCase().contains("ASK "), c.screen());
    }

    /** Whoever makes programs and games finds their tools on the desktop as soon as the floppy is installed. */
    @Test
    void kitsAppearOnTheDesktop() throws Exception {
        byte[] image = Files.readAllBytes(SOFTWARE.resolve("../freedos/palmtop.img"));
        MemoryDisk hard = new MemoryDisk(DiskGeometry.PALMTOP_2MB, Arrays.copyOf(image, 122 * 2 * 17 * 512), false);
        Console c = new Console(new Machine(new Machine.Config(Processor.I80286, Machine.AT_SPEED, 640, VideoCard.MDA,
                List.of(FloppyType.F1200K, FloppyType.F360K), List.of(hard), List.of(IoPort.COM1), new byte[128],
                () -> LocalDateTime.of(1992, 12, 24, 10, 30, 15))));
        c.await("C:\\>", 90);
        c.machine.insertFloppy(0, floppy(FloppyType.F1200K, "vikna2.img"));
        command(c, "a:", "A:\\>");
        command(c, "install", "Vikna is installed");
        command(c, "c:", "C:\\>");
        command(c, "vikna", "Terminal");
        for (String[] kit : new String[][] {{"dev.img", "BASIC"}, {"gamedev.img", "Game kit"}}) {
            assertFalse(c.screen().contains(kit[1]), c.screen());
            c.machine.insertFloppy(1, floppy(FloppyType.F360K, kit[0]));
            c.press(0x47);
            c.run(10);
            c.press(0x4D);
            c.run(10);
            c.press(0x1C);
            c.await("INSTALL.BAT", 30);
            c.type("i");
            c.run(10);
            c.press(0x1C);
            c.await("Installed. Type C:", 90);
            c.press(0x1C);
            c.await("B:\\", 30);
            c.press(0x01);
            c.await("Terminal", 30);
            c.await(kit[1], 30);
        }
        // With so many programs the menu of Otaman once wrote behind its end
        c.machine.key(0x38);
        c.press(0x2D);
        c.machine.key(0xB8);
        c.await("end your Vikna session", 20);
        c.type("y");
        c.await("B:\\>", 30);
        for (String more : new String[] {"pbx.img", "comm.img", "bbs.img", "operator.img", "otaman.img"}) {
            c.machine.insertFloppy(1, floppy(FloppyType.F360K, more));
            command(c, "b:", "B:\\>");
            command(c, "install", "nstalled");
            command(c, "c:", "C:\\>");
        }
        command(c, "oc", "10Quit");
        c.press(0x3C);
        for (String program : new String[] {"Editor", "BASIC", "Game kit", "Modem calls", "BBS", "Exchange", "Mobile net", "Network"}) {
            c.await(program, 20);
        }
        c.press(0x50);
        c.run(20);
        c.press(0x01);
        c.run(20);
        c.press(0x3C);
        c.await("Game kit", 20);
    }

    /** Software comes on two kinds of floppies. Once the small ones were forgotten and lacked the programs for Vikna. */
    @Test
    void bothFloppiesHaveTheSameFiles() throws Exception {
        try (var all = Files.list(SOFTWARE)) {
            for (Path small : all.filter(p -> p.toString().endsWith("_720.img")).toList()) {
                String name = small.getFileName().toString().replace("_720", "");
                assertEquals(files(SOFTWARE.resolve(name)), files(small), name);
            }
        }
    }

    /** Name and size of each file, in the root of a FAT12 floppy. */
    private static java.util.Set<String> files(Path image) throws Exception {
        var data = java.nio.ByteBuffer.wrap(Files.readAllBytes(image)).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        int root = 512 * (data.getShort(14) + data.get(16) * data.getShort(22));
        var files = new java.util.TreeSet<String>();
        for (int at = root; at < root + 32 * data.getShort(17); at += 32) {
            if (data.get(at) > 0 && (data.get(at + 11) & 8) == 0) {
                byte[] name = new byte[11];
                data.get(at, name);
                files.add(new String(name, java.nio.charset.StandardCharsets.US_ASCII) + " " + data.getInt(at + 28));
            }
        }
        assertTrue(files.size() > 2, image.toString());
        return files;
    }
}
