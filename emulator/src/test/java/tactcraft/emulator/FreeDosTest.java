package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The whole story of a new XT: install FreeDOS from the floppy, then work from the hard disk. */
class FreeDosTest {
    @Test
    void installsFromOneFloppyAndBootsFromTheHardDisk(@TempDir Path folder) throws Exception {
        Path image = Path.of(System.getProperty("freedos.image"));
        assumeTrue(Files.exists(image), "run gradle :emulator:freedosFloppy first");
        MemoryDisk setup = new MemoryDisk(FloppyType.F360K.geometry(), Files.readAllBytes(image), true);

        try (FileDisk hardDisk = new FileDisk(DiskGeometry.HARD_DISK_20MB, folder.resolve("c.img"))) {
            Console c = new Console(new Machine(
                    Console.config(Machine.XT_SPEED, FloppyType.F360K, List.of(hardDisk), new byte[128])));
            c.machine.insertFloppy(0, setup);
            c.await("Step 1 of 3", 60);
            c.await("Press any key", 10);
            c.press(0x1C);
            c.await("must restart now", 60);
            c.await("restart now. Leave the floppy in the drive.\nPress any key", 10);
            c.press(0x1C);
            c.await("Step 2 of 3", 120);
            c.await("Step 3 of 3", 120);
            c.await("Press any key to restart", 300);

            c.machine.insertFloppy(0, null);
            c.press(0x1C);
            c.await("TactBIOS", 10);
            c.await("C:\\>", 60);
            assertFalse(c.screen().contains("illegal partition"), c.screen());

            c.type("echo Hello, World! > hello.txt\r");
            c.type("cls\r");
            c.type("type hello.txt\r");
            c.await("\nHello, World!", 10);
            c.type("dir c:\\freedos\r");
            c.await("bytes free", 30);
            c.type("cls\r");
            c.type("mem\r");
            c.await("640K", 30);
            c.type("cls\r");
            c.type("date /t\r");
            c.await("12-24-1990", 10);

            // The floppy drive: swapping disks is noticed, write protection is honoured.
            MemoryDisk blank = MemoryDisk.blank(FloppyType.F360K.geometry());
            c.machine.insertFloppy(0, blank);
            c.type("cls\r");
            c.type("format a: /q /u /v:DATA\r");
            c.await("ENTER", 30);
            c.press(0x1C);
            c.await("Serial Number", 60);
            c.run(100);
            c.type("n\r");
            c.run(40);
            c.type("cls\r");
            c.type("copy hello.txt a:\r");
            c.run(100);
            c.type("type a:hello.txt\r");
            c.await("\nHello, World!", 20);
            c.machine.insertFloppy(0, setup);
            c.type("cls\r");
            c.type("dir a:\r");
            c.await("KERNEL", 20);

            c.run(100);
            long before = c.executed;
            c.run(100);
            long perTick = (c.executed - before) / 100;
            assertTrue(perTick < Machine.XT_SPEED / 20 / 4, "the DOS prompt should mostly sleep, ran " + perTick);
        }
    }
}
