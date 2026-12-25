package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The whole story of a new computer: install FreeDOS from the floppy, then work from the hard disk. */
class FreeDosTest {
    @ParameterizedTest
    @EnumSource(Processor.class)
    void installsFromOneFloppyAndBootsFromTheHardDisk(Processor processor, @TempDir Path folder) throws Exception {
        int speed = switch (processor) {
            case I8086 -> Machine.XT_SPEED;
            case I80286 -> Machine.AT_SPEED;
            case I80386 -> Machine.SPEED_386;
        };
        Path image = Path.of(System.getProperty("freedos.image"));
        MemoryDisk setup = new MemoryDisk(FloppyType.F360K.geometry(), Files.readAllBytes(image), true);

        try (FileDisk hardDisk = new FileDisk(DiskGeometry.HARD_DISK_20MB, folder.resolve("c.img"))) {
            Console c = new Console(new Machine(new Machine.Config(processor, speed, processor.isAt() ? 2048 : 640, VideoCard.CGA,
                    List.of(FloppyType.F360K), List.of(hardDisk), List.of(IoPort.NET_FIRST), new byte[128], () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
            c.machine.setNetworkAddress(IoPort.NET_FIRST, new byte[] {0, 0, 0x1B, 1, 2, 3});
            c.machine.setNetworkCable(IoPort.NET_FIRST, true);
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
            assertTrue(perTick < speed / 20 / 4, "the DOS prompt should mostly sleep, ran " + perTick);

            // The network, from the hard disk and with a floppy that is write-protected
            c.machine.insertFloppy(0, new MemoryDisk(FloppyType.F360K.geometry(),
                    Files.readAllBytes(Path.of(System.getProperty("software"), "net.img")), true));
            c.type("cls\ra:\r");
            c.await("A:\\>", 20);
            c.type("install\r");
            c.await("Ready.", 120);
            c.run(60);
            c.machine.insertFloppy(0, null);
            c.type("c:\rcls\rnet 3\r");
            c.await("FTPSHARE.TXT", 30);
            c.type("share\r");
            c.await("end the server", 30);
            c.machine.key(0x38);
            c.press(0x2D);
            c.machine.key(0xB8);
            c.run(20);
            c.machine.key(0x38);
            c.press(0x2D);
            c.machine.key(0xB8);
            c.await("C:\\>", 30);
            c.type("cls\rdir c:\\share\r");
            c.await("2 dir(s)", 20);

            // The graphical shell takes over after its floppy is installed.
            c.machine.insertFloppy(0, new MemoryDisk(FloppyType.F360K.geometry(),
                    Files.readAllBytes(Path.of(System.getProperty("software"), processor == Processor.I8086 ? "otaman.img" : "vikna.img")), true));
            c.type("cls\ra:\r");
            c.await("A:\\>", 20);
            c.type("install auto\r");
            c.await("is installed", 60);
            c.run(100);
            c.restart();
            c.machine.insertFloppy(0, null);
            if (processor == Processor.I8086) {
                c.await("10Quit", 60);
                return;
            }
            for (int i = 0; i < 60 * Machine.TICKS_PER_SECOND && !c.machine.frame().isGraphics(); i++) {
                c.run(1);
            }
            assertTrue(c.machine.frame().isGraphics(), c.screen());
        }
    }

    /** Each new size of floppies, in a drive of its own and with a file that is read back. */
    @ParameterizedTest
    @EnumSource(value = FloppyType.class, names = {"F1200K", "F720K", "F1440K"})
    void formatsTheOtherFloppies(FloppyType type) throws Exception {
        Console c = new Console(new Machine(new Machine.Config(Processor.I80386, Machine.SPEED_386, 1024, VideoCard.VGA,
                List.of(FloppyType.F1200K, type), List.of(), List.of(), new byte[128], () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
        c.machine.insertFloppy(0, new MemoryDisk(FloppyType.F360K.geometry(), Files.readAllBytes(Path.of(System.getProperty("freedos.image"))), true));
        c.machine.insertFloppy(1, MemoryDisk.blank(type.geometry()));
        c.await("Press any key", 60);
        c.press(0x01);
        c.await("A:\\>", 30);
        c.type("format b: /u /v:DATA\r");
        c.await("ENTER", 30);
        c.press(0x1C);
        c.await("Serial Number", 180);
        c.run(100);
        c.type("n\r");
        c.run(40);
        c.type("cls\rcopy command.com b:\r");
        c.await("=>> b:command.com", 60);
        c.type("cls\rb:\rdir\r");
        c.await("COMMAND", 30);
        c.await("bytes free", 30);
        String[] words = c.screen().substring(0, c.screen().indexOf(" bytes free")).trim().split("\\s+");
        long free = Long.parseLong(words[words.length - 1].replaceAll("[^0-9]", ""));
        long size = type.geometry().totalBytes();
        assertTrue(free > size - 120_000 && free < size, size + ":\n" + c.screen());
    }

    private static Console prompt(MemoryDisk setup, List<FloppyType> drives) {
        Console c = new Console(new Machine(new Machine.Config(Machine.XT_SPEED, 640, VideoCard.CGA, drives, List.of(),
                new byte[128], () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
        c.machine.insertFloppy(0, setup);
        c.await("Press any key", 60);
        c.press(0x01);
        c.await("A:\\>", 30);
        return c;
    }

    @Test
    void diskcopyMakesAFloppyThatBoots() throws Exception {
        byte[] image = Files.readAllBytes(Path.of(System.getProperty("freedos.image")));
        MemoryDisk setup = new MemoryDisk(FloppyType.F360K.geometry(), image, true);
        MemoryDisk one = MemoryDisk.blank(FloppyType.F360K.geometry()), two = MemoryDisk.blank(FloppyType.F360K.geometry());

        Console c = prompt(setup, List.of(FloppyType.F360K, FloppyType.F360K));
        c.type("diskcopy\r");
        c.await("Insert the floppy to copy", 20);
        c.press(0x1C);
        c.await("to overwrite", 120);
        c.press(0x1C);
        c.await("write-protected", 20);  // forgot to change it
        c.type("diskcopy\r");
        c.await("A: and press a key", 20);
        c.run(100);
        c.press(0x1C);
        c.run(60 * Machine.TICKS_PER_SECOND);
        c.machine.insertFloppy(0, one);
        c.press(0x1C);
        c.await("Copy complete", 120);
        assertArrayEquals(image, one.image());

        c = prompt(one, List.of(FloppyType.F360K, FloppyType.F360K));
        c.machine.insertFloppy(1, two);
        c.type("diskcopy b:\r");
        c.await("Insert the floppy to copy", 20);
        c.press(0x1C);
        c.await("to overwrite", 120);
        c.press(0x1C);
        c.await("Copy complete", 120);
        assertArrayEquals(image, two.image());
    }
}
