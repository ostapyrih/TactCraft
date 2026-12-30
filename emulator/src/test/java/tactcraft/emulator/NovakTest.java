package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Novak NetWork: the kernel on a server that FreeDOS was installed on. */
class NovakTest {
    private static final byte[] SERVER = {0, 0, 0x1B, 1, 2, 3}, CLIENT = {0, 0, 0x1B, 1, 2, 9};
    private static final int ALT = 0x38, ESC = 0x01, ENTER = 0x1C;

    private static Machine machine(int memory, IoPort card, Disk... disks) {
        Machine m = new Machine(new Machine.Config(Processor.I80386, Machine.SPEED_386, memory, VideoCard.VGA, List.of(FloppyType.F1440K),
                List.of(disks), List.of(card), new byte[128], () -> LocalDateTime.of(1993, 5, 24, 10, 30, 15)));
        m.setNetworkAddress(card, SERVER);
        m.setNetworkCable(card, true);
        return m;
    }

    private static MemoryDisk floppy(String property, String file) throws Exception {
        String folder = System.getProperty(property);
        return new MemoryDisk(FloppyType.F720K.geometry(), Files.readAllBytes(file == null ? Path.of(folder.replace(".img", "_720.img")) : Path.of(folder, file)), true);
    }

    /** FreeDOS on the first disk, an empty volume on the second. */
    private static Console install(Disk first, Disk second) throws Exception {
        Console c = new Console(machine(16384, IoPort.NET_FIRST_16, first, second));
        c.machine.insertFloppy(0, floppy("freedos.image", null));
        c.await("Press any key", 60);
        c.press(ENTER);
        c.await("restart now. Leave the floppy in the drive.\nPress any key", 120);
        c.press(ENTER);
        c.await("Press any key to restart", 400);
        c.machine.insertFloppy(0, null);
        c.press(ENTER);
        c.await("C:\\>", 90);
        c.type("fdisk /auto 2\r");
        c.run(200);
        c.restart();
        c.await("C:\\>", 90);
        c.type("cls\rformat d: /q /u /v:DATA\r");
        c.await("YES", 60);
        c.type("YES\r");
        c.await("Serial Number", 60);
        c.run(100);
        c.machine.insertFloppy(0, floppy("software", "novak.img"));
        c.type("cls\rmd c:\\novak\rcopy a:server.com c:\\novak\r");
        c.await("=>>", 30);
        c.run(100);
        c.type("cls\rc:\\novak\\server\r");
        return c;
    }

    /** Somebody asks who is there. */
    private static void assertAnswers(Console c, IoPort card) {
        byte[] find = new byte[60];
        Arrays.fill(find, 0, 6, (byte) -1);
        System.arraycopy(CLIENT, 0, find, 6, 6);
        System.arraycopy(new byte[] {(byte) 0x88, (byte) 0xB5, 'N', 'V', 1, 1}, 0, find, 12, 6);
        for (int i = 0; i < 200; i++) {  // more than the ring of the card holds
            c.machine.takeFrames(card);
            c.machine.receiveFrames(card, List.of(new EthernetFrame(0, find)));
            c.run(1);
            byte[] answer = c.machine.takeFrames(card).getFirst().data();
            assertArrayEquals(CLIENT, Arrays.copyOf(answer, 6));
            assertEquals(2, answer[17]);
            assertEquals("NOVAK_1", new String(answer, 18, 7, StandardCharsets.US_ASCII));
        }
    }

    @Test
    void startsFromDosAndKeepsItsFiles(@TempDir Path folder) throws Exception {
        try (FileDisk first = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("c.img"));
             FileDisk second = new FileDisk(DiskGeometry.HARD_DISK_300MB, folder.resolve("d.img"))) {
            Console c = install(first, second);
            c.await("File server name:", 20);
            c.type("Novak 1\r");
            c.await("Mounting volume VOL1", 30);
            c.await("address 00:00:1B:01:02:03", 30);
            c.await("NOVAK_1:", 20);
            c.type("volumes\r");
            c.await("VOL1", 10);
            c.run(20);

            assertAnswers(c, IoPort.NET_FIRST_16);

            // Asleep, it costs next to nothing. A world that is saved meanwhile goes on.
            c.run(20);
            long before = c.executed;
            c.run(200);
            long perTick = (c.executed - before) / 200;
            assertTrue(perTick < Machine.SPEED_386 / 20 / 50, "idle takes " + perTick);

            ByteArrayOutputStream saved = new ByteArrayOutputStream();
            c.machine.save(saved);
            c = new Console(machine(16384, IoPort.NET_FIRST_16, first, second));
            c.machine.load(new ByteArrayInputStream(saved.toByteArray()));

            c.machine.key(ALT);
            c.press(ESC);
            c.machine.key(ALT | 0x80);
            c.await("Processor busy", 5);
            c.run(60);
            c.press(ESC);
            c.type("load ne2000\rconfig\r");
            c.await("200 received", 5);

            c.type("down\r");
            c.await("The server is down", 10);
            c.type("exit\r");
            c.await("TactBIOS", 10);
            c.await("C:\\>", 90);
            c.type("cls\rtype c:\\novak\\sys\\system\\server.log\r");
            c.await("Server NOVAK_1 went down", 20);

            // The next start asks nothing
            c.type("cls\rc:\\novak\\server\r");
            c.await("NOVAK_1:", 60);

            // Little memory, and an old card in the other place
            c = new Console(machine(2048, IoPort.NET_SECOND, first, second));
            c.await("C:\\>", 90);
            c.type("cls\rc:\\novak\\server\r");
            c.await("There is no network card at port 300", 60);
            c.type("load ne1000 port=340 int=9\r");
            c.await("address 00:00:1B:01:02:03", 10);
            assertAnswers(c, IoPort.NET_SECOND);
            c.type("config\r");
            c.await("200 received, 200 sent, 0 lost", 10);
        }
    }
}
