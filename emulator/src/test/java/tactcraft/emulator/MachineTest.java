package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MachineTest {
    private static final int DEL = 0x53, F8 = 0x42, F10 = 0x44, DOWN = 0x50, RIGHT = 0x4D;
    private final byte[] cmos = new byte[128];

    private Console console(Disk... hardDisks) {
        return new Console(new Machine(Console.config(Machine.XT_SPEED, FloppyType.F360K, List.of(hardDisks), cmos)));
    }

    /** A 360 KB floppy whose boot sector prints a text and then runs the given code. */
    private static MemoryDisk bootable(String text, String code) {
        MemoryDisk disk = MemoryDisk.blank(FloppyType.F360K.geometry());
        byte[] tail = HexFormat.of().parseHex(code.isEmpty() ? "F4EBFD" : code);
        // mov si,7C80 / next: lodsb / or al,al / jz done / mov ah,0E / int 10 / jmp next / done:
        byte[] print = HexFormat.of().parseHex("BE807CAC08C07406B40ECD10EBF5");
        byte[] message = text.getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(print, 0, disk.image(), 0, print.length);
        System.arraycopy(tail, 0, disk.image(), print.length, tail.length);
        System.arraycopy(message, 0, disk.image(), 0x80, message.length);
        disk.image()[510] = 0x55;
        disk.image()[511] = (byte) 0xAA;
        return disk;
    }

    private static Disk bootableHardDisk(String text) {
        DiskGeometry g = DiskGeometry.HARD_DISK_20MB;
        byte[] image = Arrays.copyOf(bootable(text, "").image(), (int) g.totalBytes());
        return new MemoryDisk(g, image, false);
    }

    @Test
    void reportsHardwareAndMissingSystem() {
        Console c = console(MemoryDisk.blank(DiskGeometry.HARD_DISK_20MB));
        c.await("No operating system found", 10);
        assertTrue(c.screen().contains("640 KB OK"));
        assertTrue(c.screen().contains("Floppy drive A:   empty"));
        assertTrue(c.screen().contains("Hard disk C:      20 MB"));
    }

    @Test
    void waitingCostsAlmostNothing() {
        Console c = console();
        c.await("No operating system found", 10);
        long before = c.executed;
        c.run(200);
        assertTrue((c.executed - before) / 200 < 100, "ran " + (c.executed - before) / 200 + " per tick");
    }

    @Test
    void neverExceedsItsBudget() {
        Console c = console();
        c.machine.insertFloppy(0, bootable("busy", "EBFE"));
        c.await("busy", 10);
        assertEquals(Machine.XT_SPEED / 20, c.machine.runTick());
    }

    @Test
    void bootsTheFloppyBeforeTheHardDisk() {
        Console c = console(bootableHardDisk("from C"));
        c.machine.insertFloppy(0, bootable("from A", ""));
        c.await("from A", 10);
    }

    @Test
    void bootMenuOverridesTheOrderOnce() {
        Console c = console(bootableHardDisk("from C"));
        c.machine.insertFloppy(0, bootable("from A", ""));
        c.await("Press F8", 5);
        c.press(F8);
        c.await("Boot menu", 5);
        c.type("2");  // not installed: ignored
        c.run(5);
        assertTrue(c.screen().contains("Boot menu"));
        c.press(DOWN);
        c.press(0x1C);
        c.await("from C", 10);
    }

    @Test
    void setupKeepsTheBootOrderInCmos() {
        Console c = console(bootableHardDisk("from C"));
        c.await("DEL to enter setup", 5);
        c.press(DEL);
        c.await("Setup", 5);
        for (int i = 0; i < 5; i++) {
            c.press(DOWN);
        }
        c.press(RIGHT);
        c.press(RIGHT);
        c.await("First boot device  Hard disk C:", 2);
        c.press(F10);
        c.await("Press F8", 5);

        Console later = console(bootableHardDisk("from C"));  // same CMOS, new machine
        later.machine.insertFloppy(0, bootable("from A", ""));
        later.await("from C", 10);
    }

    @Test
    void setupChangesTheClock() {
        Console c = console();
        c.await("DEL to enter setup", 5);
        c.press(DEL);
        c.await("Year               1990", 5);
        c.press(RIGHT);
        c.press(F10);
        c.await("Press F8", 5);
        c.press(DEL);
        c.await("Year               1991", 5);
    }

    @Test
    void ctrlAltDelRestarts() {
        Console c = console();
        c.machine.insertFloppy(0, bootable("running", ""));
        c.await("running", 10);
        c.restart();
        assertFalse(c.screen().contains("running"));
        c.await("running", 10);
    }

    /** The button in the game sends all six codes at once. */
    @Test
    void ctrlAltDelWorksAgainAndAgain() {
        Console c = console();
        c.machine.insertFloppy(0, bootable("running", ""));
        for (int i = 0; i < 4; i++) {
            c.await("running", 10);
            for (int code : new int[] {0x1D, 0x38, 0x53, 0x9D, 0xB8, 0xD3}) {
                c.machine.key(code);
            }
            c.run(4);
            assertFalse(c.screen().contains("running"), "restart " + (i + 1));
        }
        c.await("Press F8", 5);
        c.press(F8);
        c.await("Boot menu", 5);
    }

    @Test
    void resetFreesAProgramThatHangs() {
        Console c = console();
        c.machine.insertFloppy(0, bootable("hung", "FAEBFE"));  // cli / jmp $
        c.await("hung", 10);
        c.machine.reset();
        c.run(4);
        assertTrue(c.screen().contains("TactBIOS"));
        c.await("hung", 10);
    }

    /** A floppy with programs says so, and the computer goes on with the hard disk. */
    @Test
    void goesOnAfterAFloppyWithoutSystem() throws Exception {
        for (String name : new String[] {"office.img", "pbx.img"}) {
            byte[] image = java.nio.file.Files.readAllBytes(java.nio.file.Path.of(System.getProperty("software"), name));
            Console c = console(bootableHardDisk("from C"));
            c.machine.insertFloppy(0, new MemoryDisk(FloppyType.F360K.geometry(), image.clone(), false));
            c.await("from C", 10);
            assertTrue(c.screen().contains("programs on it, but no system"), c.screen());

            for (Console none : new Console[] {console(), console(MemoryDisk.blank(DiskGeometry.HARD_DISK_20MB))}) {
                none.machine.insertFloppy(0, new MemoryDisk(FloppyType.F360K.geometry(), image.clone(), false));
                none.await("No operating system found", 10);
                none.run(100);
                assertTrue(none.screen().indexOf("but no system") == none.screen().lastIndexOf("but no system"), "tried once");
                none.machine.insertFloppy(0, bootable("from A", ""));
                none.run(10);
                none.press(0x01);
                none.run(20);
                none.press(0x01);
                none.await("from A", 10);
            }

            // Copies that players made before: their sector jumps to a hard disk, even to an empty one
            byte[] old = HexFormat.of().parseHex("FA31C08ED88EC0FCB90001BE007CBF0080F3A5EA56000008B80102BB007CBA8000B90100CD137205EA007C0000CD19");
            java.util.Arrays.fill(image, 0x3E, 510, (byte) 0);
            System.arraycopy(old, 0, image, 0x3E, old.length);
            Console c2 = console(MemoryDisk.blank(DiskGeometry.HARD_DISK_20MB));
            c2.machine.insertFloppy(0, new MemoryDisk(FloppyType.F360K.geometry(), image, false));
            c2.await("No operating system found", 10);
        }
    }

    @Test
    void bootsAFloppyInsertedAfterwards() {
        Console c = console(MemoryDisk.blank(DiskGeometry.HARD_DISK_20MB));
        c.await("No operating system found", 10);
        c.run(20);
        c.machine.insertFloppy(0, MemoryDisk.blank(FloppyType.F360K.geometry()));
        c.run(200);
        assertTrue(c.screen().lastIndexOf("No operating system") > c.screen().indexOf("No operating system"),
                "a blank floppy is tried once");
        c.machine.insertFloppy(0, null);
        c.run(5);
        c.machine.insertFloppy(0, bootable("from A", ""));
        c.await("from A", 5);
    }

    @Test
    void teletypeScrollsAndWraps() {
        Console c = console();
        c.machine.insertFloppy(0, bootable("x".repeat(81) + "\r\n" + "\n".repeat(30) + "last", ""));
        c.await("last", 10);
        String[] lines = c.screen().split("\n", -1);
        assertEquals("last", lines[24]);
        assertEquals("", lines[23]);
    }

    @Test
    void aDriveRejectsDenserFloppies() {
        assertTrue(FloppyType.F1200K.reads(FloppyType.F360K));
        assertFalse(FloppyType.F360K.reads(FloppyType.F1200K));
        assertFalse(FloppyType.F1440K.reads(FloppyType.F360K));
        Console c = console();
        c.machine.insertFloppy(0, MemoryDisk.blank(FloppyType.F1200K.geometry()));
        c.await("Floppy drive A:   empty", 10);
    }

    @Test
    void timerRunsAtTheRightSpeed() {
        Console c = console();
        // next: mov ax,40 / mov ds,ax / mov ax,[6C] / mov bx,B800 / mov es,bx / es mov [0],ax / hlt / jmp next
        c.machine.insertFloppy(0, bootable("go", "B840008ED8A16C00BB00B88EC326A30000F4EBEC"));
        c.await("go", 10);
        c.run(5);
        int first = ticks(c);
        c.run(2000);
        assertEquals(1820, ticks(c) - first & 0xFFFF, 2);  // 100 s at 18.2 Hz
    }

    private static int ticks(Console c) {
        byte[] memory = c.machine.frame().data();
        return memory[0] & 0xFF | (memory[1] & 0xFF) << 8;
    }

    @Test
    void fileDiskSurvivesReopening(@TempDir Path folder) throws Exception {
        Path path = folder.resolve("disk.img");
        byte[] sector = new byte[512];
        Arrays.fill(sector, (byte) 7);
        try (FileDisk disk = new FileDisk(DiskGeometry.HARD_DISK_20MB, path)) {
            disk.write(100, sector);
        }
        assertEquals(101 * 512, Files.size(path));
        try (FileDisk disk = new FileDisk(DiskGeometry.HARD_DISK_20MB, path)) {
            byte[] buffer = new byte[512];
            disk.read(100, buffer);
            assertArrayEquals(sector, buffer);
            disk.read(99, buffer);
            assertArrayEquals(new byte[512], buffer);
            disk.read(40000, buffer);
            assertArrayEquals(new byte[512], buffer);
        }
    }

    @Test
    void monochromeCardWorksWithTheSameBios() {
        Console c = new Console(new Machine(new Machine.Config(Machine.XT_SPEED, 256, VideoCard.MDA,
                List.of(FloppyType.F360K), List.of(), cmos, java.time.LocalDateTime::now)));
        c.await("256 KB OK", 5);
        c.await("Press F8", 5);
        c.press(F8);
        c.await("Boot menu", 5);
        c.run(5);
        ScreenFrame frame = c.machine.frame();
        assertEquals(VideoCard.MDA, frame.card());
        assertEquals(0x70, frame.data()[(3 * 80 + 10) * 2 + 1]);  // selection is visible without colour
    }

    @Test
    void stateSurvivesSavingAndLoading() throws Exception {
        MemoryDisk busy = bootable("counting", "B840008ED8A16C00BB00B88EC326A30000F4EBEC");
        Console original = console();
        original.machine.insertFloppy(0, busy);
        original.await("counting", 10);
        original.run(20);
        java.io.ByteArrayOutputStream saved = new java.io.ByteArrayOutputStream();
        original.machine.save(saved);
        assertTrue(saved.size() < 50_000, "an idle machine should compress well: " + saved.size());

        Console restored = console();
        restored.machine.insertFloppy(0, busy);
        restored.machine.load(new java.io.ByteArrayInputStream(saved.toByteArray()));
        assertTrue(original.machine.frame().sameAs(restored.machine.frame()));
        original.run(100);
        restored.run(100);
        assertTrue(original.machine.frame().sameAs(restored.machine.frame()));
    }

    @Test
    void damagedStateIsRejected() {
        Console c = console();
        assertThrows(java.io.IOException.class,
                () -> c.machine.load(new java.io.ByteArrayInputStream(new byte[100])));
    }

    @Test
    void processorLoadFollowsTheProgram() {
        Console c = console();
        c.await("No operating system found", 10);
        c.run(20);
        assertTrue(c.machine.activity().cpu() < 0.05, "waiting: " + c.machine.activity().cpu());
        Console busy = console();
        busy.machine.insertFloppy(0, bootable("busy", "EBFE"));
        busy.await("busy", 10);
        busy.run(1);
        assertEquals(1, busy.machine.activity().cpu(), 0.01);
    }

    @Test
    void floppyMotorStopsTwoSecondsAfterTheLastAccess() {
        Console c = console();
        c.machine.insertFloppy(0, bootable("loaded", ""));
        assertFalse(c.machine.activity().floppyMotor(0));
        c.await("loaded", 10);
        assertTrue(c.machine.activity().floppyMotor(0));
        c.run(30);
        assertTrue(c.machine.activity().floppyMotor(0), "1.5 s later");
        c.run(20);
        assertFalse(c.machine.activity().floppyMotor(0), "2.5 s later");
    }

    @Test
    void headsMoveOnlyWhenAnotherCylinderIsRead() {
        // Reads cylinder 39 twice, then stops: mov ax,0201 / mov bx,1000 / mov cx,2701 / xor dx,dx / int 13, and again.
        String read = "B80102BB0010B9012731D2CD13";
        Console c = console();
        c.machine.insertFloppy(0, bootable("", read + read + "F4EBFD"));
        java.util.List<HeadMove> moves = new java.util.ArrayList<>();
        for (int i = 0; i < 200; i++) {
            c.run(1);
            moves.addAll(c.machine.headMoves());
        }
        assertEquals(1, moves.size(), moves.toString());
        assertEquals(39, moves.getFirst().cylinders());
        assertFalse(moves.getFirst().hardDisk());
        assertTrue(moves.getFirst().delayMillis() <= 50);
    }

    @Test
    void hardDiskWorksOnlyWhileItIsUsed() {
        Console c = console(bootableHardDisk("from C"));
        boolean used = false;
        for (int i = 0; i < 200; i++) {
            c.run(1);
            used |= c.machine.activity().hardDisk();
        }
        assertTrue(c.screen().contains("from C"));
        assertTrue(used);
        assertFalse(c.machine.activity().hardDisk());
    }
}
