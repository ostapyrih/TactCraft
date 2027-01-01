package tactcraft.emulator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

/** Makes the disk that a new palmtop comes with: FreeDOS, installed from the floppy. */
final class PalmtopDisk {
    private PalmtopDisk() { }

    public static void main(String[] args) throws IOException {
        MemoryDisk setup = new MemoryDisk(FloppyType.F360K.geometry(), Files.readAllBytes(Path.of(args[0])), true);
        Path image = Path.of(args[1]);
        Files.deleteIfExists(image);
        try (FileDisk disk = new FileDisk(DiskGeometry.PALMTOP_2MB, image)) {
            Console c = new Console(new Machine(new Machine.Config(Machine.XT_SPEED, 640, VideoCard.CGA, List.of(FloppyType.F360K),
                    List.of(disk), List.of(IoPort.COM1), new byte[128], () -> LocalDateTime.of(1993, 5, 14, 12, 0))));
            c.machine.insertFloppy(0, setup);
            c.await("Press any key", 60);
            c.press(0x1C);
            c.await("restart now. Leave the floppy in the drive.\nPress any key", 60);
            c.press(0x1C);
            c.await("Press any key to restart", 300);
            c.machine.insertFloppy(0, null);
            c.press(0x1C);
            c.await("C:\\>", 90);
            // There is no floppy drive to use these with.
            for (String program : List.of("diskcopy", "format", "sys", "fdisk", "vinfo", "fddone")) {
                c.type("del \\freedos\\" + program + ".*\r");
                c.run(60);
            }
            // But there is one with a cable, and there are the drives of other computers.
            c.machine.insertFloppy(0, new MemoryDisk(FloppyType.F360K.geometry(),
                    Files.readAllBytes(image.resolveSibling("../software/drives.img").normalize()), true));
            c.type("cls\ra:\rinstall link\r");
            c.await("Ready. Restart", 60);
            c.run(60);
            c.type("install battery\r");
            c.await("Ready. Type BATTERY", 60);
            c.run(60);
            c.type("c:\r");
            c.run(20);
            c.type("echo echo A: memory card   C: disk   D: portable drive or other computer>> \\fdauto.bat\r");
            c.run(20);
            // Its windows come last: from here on they are what one sees.
            c.machine.insertFloppy(0, null);
        }
        try (FileDisk disk = new FileDisk(DiskGeometry.PALMTOP_2MB, image)) {
            Console c = new Console(new Machine(new Machine.Config(Machine.XT_SPEED, 640, VideoCard.CGA, List.of(FloppyType.CARD),
                    List.of(disk), List.of(IoPort.COM1), new byte[128], () -> LocalDateTime.of(1993, 5, 14, 12, 0))));
            c.machine.setBattery(new BatteryGauge(100, false, false, 120));
            c.await("C:\\>", 90);
            c.machine.insertFloppy(0, new MemoryDisk(DiskGeometry.CARD_512K,
                    Files.readAllBytes(image.resolveSibling("../software/pocket.img").normalize()), true));
            c.type("a:\rinstall\r");
            c.await("Type VIKNA to open it", 60);
            c.run(60);
            c.type("c:\r");
            c.run(20);
            c.type("cls\rdir \\freedos\r");
            c.await("bytes free", 30);
            c.run(60);
            System.out.println(c.screen());
        }
    }
}
