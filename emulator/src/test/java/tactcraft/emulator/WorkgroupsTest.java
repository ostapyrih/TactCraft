package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Three computers with Vikna for Workgroups on one cable, installed from the floppies that players get. */
class WorkgroupsTest {
    private static final int ESC = 0x01, ENTER = 0x1C, F3 = 0x3D, F4 = 0x3E, BACKSPACE = 0x0E, RIGHT = 0x4D, DOWN = 0x50;
    private static final IoPort NET = IoPort.NET_FIRST_16;

    private static final MemoryDisk[] disks = new MemoryDisk[3];
    private List<Console> all;

    private static MemoryDisk floppy(FloppyType type, String name) throws Exception {
        return new MemoryDisk(type.geometry(), Files.readAllBytes(Path.of(System.getProperty("software"), name)), true);
    }

    private static void command(Console c, String text) {
        c.type("cls\r");
        c.run(6);
        c.type(text + "\r");
        c.run(20);
    }

    private static Console install(int number) {
        try {
            byte[] image = Files.readAllBytes(Path.of(System.getProperty("software"), "../freedos/palmtop.img"));
            DiskGeometry geometry = DiskGeometry.PALMTOP_2MB;
            MemoryDisk hard = new MemoryDisk(geometry, Arrays.copyOf(image, 122 * 2 * 17 * 512), false);
            disks[number - 1] = hard;
            Console c = new Console(new Machine(new Machine.Config(number == 3 ? Processor.I80386 : Processor.I80286, Machine.AT_SPEED, 640,
                    number == 3 ? VideoCard.VGA : VideoCard.EGA, List.of(FloppyType.F1200K), List.of(hard), List.of(NET), new byte[128],
                    () -> LocalDateTime.of(1992, 12, 24, 10, 30, 15))));
            c.machine.setNetworkAddress(NET, new byte[] {0, 0, 0x1B, 1, 2, (byte) number});
            c.machine.setNetworkCable(NET, true);
            c.await("C:\\>", 90);
            c.machine.insertFloppy(0, floppy(FloppyType.F1200K, "vikna2.img"));
            command(c, "copy /y a:\\vikna.com c:\\freedos");
            c.await("vikna.com\nC:", 60);
            c.machine.insertFloppy(0, floppy(FloppyType.F360K, "net.img"));
            command(c, "a:");
            command(c, "install");
            c.await("Ready. Take out", 90);
            command(c, "net " + number);
            c.await("FTPSRV_PASSWORD", 60);
            c.machine.insertFloppy(0, floppy(FloppyType.F1200K, "workgroups.img"));
            command(c, "install");
            c.await("Workgroups is installed", 60);
            if (number == 1) {
                command(c, "md c:\\share");
                command(c, "copy workgrp.asm c:\\share");
                c.run(60);
                command(c, "copy readme.txt c:\\share\\news.txt");
                c.run(60);
            }
            command(c, "c:");
            command(c, "vikna");
            return c;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void run(int ticks) {
        for (int i = 0; i < ticks; i++) {
            all.forEach(c -> c.run(1));
            for (Console from : all) {
                List<EthernetFrame> sent = from.machine.takeFrames(NET);
                if (!sent.isEmpty()) {
                    all.stream().filter(c -> c != from).forEach(c -> c.machine.receiveFrames(NET, sent));
                }
            }
        }
    }

    private static String text(Console c) { return c.machine.frame().isGraphics() ? ViknaTest.picture(c.machine.frame()) : c.screen(); }

    private void see(int number, String text) {
        Console c = all.get(number - 1);
        for (int i = 0; i < 150; i++) {
            if (text(c).contains(text)) {
                return;
            }
            run(4);
        }
        throw new AssertionError("\"" + text + "\" did not appear at " + number + ":\n"
                + String.join("\n----\n", all.stream().map(WorkgroupsTest::text).toList()));
    }

    private void type(int number, String text) {
        for (char key : text.toCharArray()) {
            all.get(number - 1).type(String.valueOf(key));
            run(2);
        }
        run(8);
    }

    private void press(int number, int... keys) {
        for (int key : keys) {
            all.get(number - 1).press(key);
            run(6);
        }
    }

    private void shot(int number, String name) throws Exception { VgaTest.shot(all.get(number - 1).machine.frame(), name); }

    @Test
    void neighboursTalkAndShareFiles() throws Exception {
        all = IntStream.rangeClosed(1, 3).parallel().mapToObj(WorkgroupsTest::install).toList();
        for (int i = 1; i <= 3; i++) {
            see(i, "Workgroups");
            type(i, "w");
            press(i, ENTER);
            see(i, "My name");
        }
        see(1, "Computer 2 is here.");
        see(1, "Computer 3 is here.");
        see(3, "Computer 1 is here.");
        assertFalse(text(all.get(0)).contains("Computer 1 is here."));

        press(1, F4);
        see(1, "Name of this computer");
        for (int i = 0; i < 10; i++) {
            press(1, BACKSPACE);
        }
        type(1, "Olena\r");
        see(1, "Workgroups - Olena");
        see(2, "Olena");

        type(2, "Who has diamonds?\r");
        see(1, "Computer 2 to all: Who has diamonds?");
        see(3, "Computer 2 to all: Who has diamonds?");
        press(1, RIGHT);
        see(1, "To Computer 2:");
        type(1, "Two stacks\r");
        see(2, "Olena: Two stacks");
        assertFalse(text(all.get(2)).contains("Two stacks"), text(all.get(2)));
        assertFalse(text(all.get(0)).contains("does not answer"));

        // Computer 2 copies a file from the first one, which goes on
        for (int i = 0; i < 3 && !text(all.get(1)).contains("To Olena:"); i++) {
            press(2, RIGHT);
        }
        see(2, "To Olena:");
        shot(2, "workgroups");
        press(2, ENTER);
        see(2, "Files of Olena");
        see(2, "WORKGRP.ASM");
        see(2, "NEWS.TXT");
        press(2, ENTER);
        see(2, "Copy it where?");
        for (int i = 0; i < 12; i++) {
            press(2, BACKSPACE);
        }
        type(2, "c:\\my.asm\r");
        see(2, "Copied to c:\\my.asm");
        shot(2, "workgroups_files");
        press(2, ESC);
        see(2, "To Olena:");
        press(2, ESC);
        see(2, "Disk A:");
        see(1, "Computer 2 has left.");
        assertTrue(text(all.get(0)).contains("Computer 3"));

        all.get(1).machine.key(0x38);  // and it has arrived whole
        all.get(1).press(0x2D);
        all.get(1).machine.key(0xB8);
        run(30);
        if (text(all.get(1)).contains("(Y)")) {
            type(2, "y");
        }
        see(2, "C:\\FREEDOS>");
        String source = Files.readString(Path.of("src/main/dos/workgrp.asm"), StandardCharsets.ISO_8859_1);
        String disk = new String(disks[1].image(), StandardCharsets.ISO_8859_1);
        assertTrue(disk.contains(source) || disk.contains(source.replace("\n", "\r\n")), "the copy differs");

        press(1, F3);
        see(1, "To everybody:");
        press(1, DOWN, ESC);
        see(1, "Disk A:");
        type(1, "w");
        press(1, ENTER);
        see(1, "Workgroups - Olena");
    }
}
