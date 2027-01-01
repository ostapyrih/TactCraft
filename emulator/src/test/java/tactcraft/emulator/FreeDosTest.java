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
        // The floppies that are sold for each computer. The 386 has only a 3.5" drive.
        boolean small = processor == Processor.I80386;
        FloppyType drive = small ? FloppyType.F1440K : processor.isAt() ? FloppyType.F1200K : FloppyType.F360K;
        FloppyType size = small ? FloppyType.F720K : FloppyType.F360K;
        String suffix = small ? "_720.img" : ".img";
        int speed = switch (processor) {
            case I8086 -> Machine.XT_SPEED;
            case I80286 -> Machine.AT_SPEED;
            case I80386 -> Machine.SPEED_386;
        };
        Path image = Path.of(System.getProperty("freedos.image").replace(".img", suffix));
        MemoryDisk setup = new MemoryDisk(size.geometry(), Files.readAllBytes(image), true);

        try (FileDisk hardDisk = new FileDisk(DiskGeometry.HARD_DISK_20MB, folder.resolve("c.img"))) {
            Console c = new Console(new Machine(new Machine.Config(processor, speed, processor.isAt() ? 2048 : 640, small ? VideoCard.VGA : VideoCard.CGA,
                    List.of(drive), List.of(hardDisk), List.of(IoPort.NET_FIRST), new byte[128], () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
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
            MemoryDisk blank = MemoryDisk.blank(drive.geometry());
            c.machine.insertFloppy(0, blank);
            c.type("cls\r");
            c.type("format a: /q /u /v:DATA\r");
            c.await("ENTER", 30);
            c.press(0x1C);
            c.await("Serial Number", 180);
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
            c.machine.insertFloppy(0, new MemoryDisk(size.geometry(),
                    Files.readAllBytes(Path.of(System.getProperty("software"), "net" + suffix)), true));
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
            c.machine.insertFloppy(0, new MemoryDisk(drive.geometry(),
                    Files.readAllBytes(Path.of(System.getProperty("software"), small ? "vikna3.img" : processor.isAt() ? "vikna2.img" : "otaman.img")), true));
            c.type("cls\ra:\r");
            c.await("A:\\>", 20);
            c.type(processor == Processor.I8086 ? "install auto\r" : "install\r");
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

    /** The disks of a server: FreeDOS on the first, and what fdisk and format make of the second. */
    @Test
    void installsOnTheDisksOfAServer(@TempDir Path folder) throws Exception {
        try (FileDisk first = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("c.img"));
             FileDisk second = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("d.img"))) {
            Console c = new Console(new Machine(new Machine.Config(Processor.I80386, Machine.SPEED_386, 16384, VideoCard.VGA,
                    List.of(FloppyType.F1440K), List.of(first, second), List.of(), new byte[128], () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
            c.machine.insertFloppy(0, new MemoryDisk(FloppyType.F720K.geometry(),
                    Files.readAllBytes(Path.of(System.getProperty("freedos.image").replace(".img", "_720.img"))), true));
            c.await("Press any key", 60);
            c.press(0x1C);
            c.await("restart now. Leave the floppy in the drive.\nPress any key", 120);
            c.press(0x1C);
            c.await("Press any key to restart", 400);
            c.machine.insertFloppy(0, null);
            c.press(0x1C);
            c.await("C:\\>", 90);
            assertTrue(freeBytes(c, "c:") > 280_000_000, c.screen());
            c.type("cls\rfdisk /auto 2\r");
            c.await("C:\\>", 60);
            c.run(100);
            c.restart();
            c.await("C:\\>", 90);
            c.type("cls\rformat d: /q /u /v:DATA\r");
            for (int i = 0; i < 2000 && !c.screen().contains("Serial Number"); i++) {
                c.run(1);
                if (c.screen().contains("YES")) {
                    c.type("YES\r");
                }
            }
            c.await("Serial Number", 60);
            c.run(100);
            c.type("copy c:\\command.com d:\r");
            c.run(100);
            assertTrue(freeBytes(c, "d:") > 290_000_000, c.screen());
        }
    }

    private static long freeBytes(Console c, String drive) {
        c.type("cls\rdir " + drive + "\r");
        c.await("bytes free", 60);
        String[] words = c.screen().substring(0, c.screen().indexOf(" bytes free")).trim().split("\\s+");
        return Long.parseLong(words[words.length - 1].replaceAll("[^0-9]", ""));
    }

    /** Each new size of floppies, in a drive of its own and with a file that is read back. */
    @ParameterizedTest
    @EnumSource(value = FloppyType.class, names = {"F1200K", "F720K", "F1440K"})
    void formatsTheOtherFloppies(FloppyType type) throws Exception {
        Console c = new Console(new Machine(new Machine.Config(Processor.I80386, Machine.SPEED_386, 1024, VideoCard.VGA,
                List.of(FloppyType.F1200K, type), List.of(), List.of(), new byte[128], () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
        c.machine.insertFloppy(0, new MemoryDisk(FloppyType.F360K.geometry(), Files.readAllBytes(Path.of(System.getProperty("freedos.image"))), true));
        MemoryDisk data = MemoryDisk.blank(type.geometry());
        c.machine.insertFloppy(1, data);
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

        // Forgotten in the drive, it does not hang the computer
        c = new Console(new Machine(new Machine.Config(Machine.XT_SPEED, 640, VideoCard.CGA, List.of(type), List.of(),
                new byte[128], () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
        c.machine.insertFloppy(0, data);
        c.await("No operating system found", 20);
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

    /** With one drive. A floppy that does not fit into the memory is copied in parts. */
    @ParameterizedTest
    @EnumSource(value = FloppyType.class, names = {"F1200K", "F720K", "F1440K"})
    void diskcopyKnowsEverySize(FloppyType type) throws Exception {
        String folder = System.getProperty("software"), freedos = System.getProperty("freedos.image");
        byte[] image = Files.readAllBytes(Path.of(folder, type == FloppyType.F1200K ? "vikna2.img" : type == FloppyType.F720K ? "pbx_720.img" : "vikna3.img"));
        image[image.length - 1] = 77;
        FloppyType system = type == FloppyType.F1200K ? FloppyType.F360K : FloppyType.F720K;
        MemoryDisk source = new MemoryDisk(type.geometry(), image, true), copy = MemoryDisk.blank(type.geometry());
        Console c = new Console(new Machine(new Machine.Config(Processor.I80386, Machine.SPEED_386, 1024, VideoCard.VGA,
                List.of(type), List.of(), List.of(), new byte[128], () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
        c.machine.insertFloppy(0, new MemoryDisk(system.geometry(),
                Files.readAllBytes(Path.of(system == FloppyType.F360K ? freedos : freedos.replace(".img", "_720.img"))), true));
        c.await("Press any key", 60);
        c.press(0x01);
        c.await("A:\\>", 30);
        c.type("diskcopy\r");
        boolean reading = true;
        int parts = 0;
        while (!c.screen().contains("Copy complete")) {
            for (int i = 0; i < 2000 && !lastLine(c).startsWith(reading ? "Insert the floppy to copy" : "Insert the floppy to overwrite"); i++) {
                c.run(1);
            }
            assertTrue(lastLine(c).startsWith("Insert"), c.screen());
            c.run(20);
            c.machine.insertFloppy(0, reading ? source : copy);
            c.press(0x1C);
            c.run(10);
            for (int i = 0; i < 2000 && !lastLine(c).startsWith("Insert") && !c.screen().contains("Copy complete"); i++) {
                c.run(1);
            }
            assertFalse(c.screen().contains("Cannot"), c.screen());
            parts += reading ? 1 : 0;
            reading = !reading;
        }
        assertArrayEquals(image, copy.image());
        assertTrue(parts < 5, parts + " parts");
    }

    private static String lastLine(Console c) {
        String[] lines = c.screen().stripTrailing().split("\n");
        return lines[lines.length - 1];
    }
}
