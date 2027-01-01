package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The memory card that installs FreeDOS on a palmtop, which has no floppy drive. */
class PalmtopCardTest {
    private static final Path FREEDOS = Path.of(System.getProperty("freedos.image"));
    private static final int ENTER = 0x1C;

    @TempDir
    Path folder;
    private Console c;

    private FileDisk start(byte[] contents) throws Exception {
        Path image = folder.resolve("disk.img");
        if (contents != null) {
            Files.write(image, contents);
        }
        FileDisk disk = new FileDisk(DiskGeometry.PALMTOP_2MB, image);
        c = new Console(new Machine(new Machine.Config(Machine.XT_SPEED, 640, VideoCard.CGA, List.of(FloppyType.CARD),
                List.of(disk), List.of(IoPort.COM1), new byte[128], () -> LocalDateTime.of(1993, 5, 14, 12, 0))));
        c.machine.insertFloppy(0, new MemoryDisk(DiskGeometry.CARD_512K, Files.readAllBytes(FREEDOS.resolveSibling("fdcard.img")), true));
        return disk;
    }

    private void finish() throws Exception {
        c.await("Press any key to restart", 300);
        c.machine.insertFloppy(0, null);
        c.press(ENTER);
        c.await("D: portable drive", 90);
        c.await("C:\\>", 30);
    }

    /** What DOS and its drivers need is the same as on a new palmtop. */
    private void isLikeNew() throws Exception {
        c.type("cls\rdir /b \\freedos\r");
        c.run(80);
        for (String file : List.of("ATTRIB.COM", "BATTERY.COM", "COMMAND.COM", "DELTREE.COM", "DRVLINK.COM", "DRVLINK.SYS", "FDAPM.COM",
                "MEM.EXE", "MORE.EXE", "TERM.COM", "XCOPY.EXE", "XFER.COM")) {
            assertTrue(c.screen().toUpperCase().contains(file), file + " is missing:\n" + c.screen());
        }
    }

    @Test
    void installsOnAnEmptyDisk() throws Exception {
        try (FileDisk disk = start(null)) {
            c.await("Press any key", 60);
            c.press(ENTER);
            c.await("restart now. Leave the card in its slot.\nPress any key", 60);
            c.press(ENTER);
            finish();
            isLikeNew();
        }
    }

    /** Somebody deleted the system. Their own files stay. */
    @Test
    void repairsADiskAndKeepsFiles() throws Exception {
        try (FileDisk disk = start(Files.readAllBytes(FREEDOS.resolveSibling("palmtop.img")))) {
            c.machine.insertFloppy(0, null);
            c.await("C:\\>", 90);
            c.type("echo my own text> my.txt\recho x> \\freedos\\vikna.aut\rdel command.com\rdel fdauto.bat\rdel fdconfig.sys\rdel \\freedos\\x*.*\r");
            c.run(100);
            c.machine.insertFloppy(0, new MemoryDisk(DiskGeometry.CARD_512K, Files.readAllBytes(FREEDOS.resolveSibling("fdcard.img")), true));
            c.machine.reset();
            c.await("Your own files stay", 60);
            c.await("Your choice:", 30);
            c.run(10);
            c.press(ENTER);
            finish();
            isLikeNew();
            // The new FDAUTO.BAT starts no shell, and installing one again has to change that
            c.type("cls\rdir \\freedos\\*.aut\r");
            c.await("File not found", 20);
            c.type("cls\rtype my.txt\r");
            c.await("my own text", 20);
        }
    }

    /** A fresh start: everything goes, but only after a second E. */
    @Test
    void erasesTheDisk() throws Exception {
        try (FileDisk disk = start(Files.readAllBytes(FREEDOS.resolveSibling("palmtop.img")))) {
            c.machine.insertFloppy(0, null);
            c.await("C:\\>", 90);
            c.type("echo my own text> my.txt\rmd games\rcopy my.txt games\r");
            c.run(100);
            c.machine.insertFloppy(0, new MemoryDisk(DiskGeometry.CARD_512K, Files.readAllBytes(FREEDOS.resolveSibling("fdcard.img")), true));
            c.machine.reset();
            c.await("Your choice:", 60);
            c.run(10);
            c.type("e");
            c.await("Enter to go back.\nYour choice:", 20);
            c.run(10);
            c.press(ENTER);
            c.await("Your choice: +\n\nDisk C: is already", 20);
            c.run(20);
            c.type("e");
            c.run(40);
            c.press(1);
            c.await("Nothing was changed.", 20);
            c.type("cls\rdir c:\r");
            c.await("MY       TXT", 20);
            c.machine.reset();
            c.await("Your choice:", 60);
            c.run(10);
            c.type("e");
            c.await("Enter to go back.\nYour choice:", 20);
            c.run(10);
            c.type("e");
            finish();
            isLikeNew();
            c.type("cls\rdir c:\r");
            c.await("bytes free", 20);
            assertFalse(c.screen().toUpperCase().contains("MY       TXT") || c.screen().contains("GAMES"), c.screen());
        }
    }

    /** The start files on the card are those of a new palmtop, too. */
    @Test
    void startsLikeANewOne() throws Exception {
        String[] screens = new String[2];
        for (int i = 0; i < 2; i++) {
            try (FileDisk disk = start(Files.readAllBytes(FREEDOS.resolveSibling("palmtop.img")))) {
                if (i == 0) {
                    c.machine.insertFloppy(0, null);
                    c.await("C:\\>", 90);
                } else {
                    c.await("Your choice:", 60);
                    c.run(10);
                    c.press(ENTER);
                    finish();
                }
                c.type("cls\rtype fdconfig.sys\rtype fdauto.bat\r");
                c.run(60);
                screens[i] = c.screen().replaceAll(" +\n", "\n");
            }
        }
        assertEquals(screens[0], screens[1]);
    }
}
