package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tactcraft.archive.ArchivePort;
import tactcraft.archive.Library;

/** The real COMM and XFER at the port of an ender archive. */
class ArchiveTest {
    @TempDir Path directory;
    private Library library;
    private ArchivePort port;
    private Console c;

    @BeforeEach
    void boot() throws Exception {
        library = new Library(directory, 4_000_000);
        port = new ArchivePort(library, null, () -> 700_000_000_000L, () -> true, null);
        c = new Console(new Machine(new Machine.Config(Machine.XT_SPEED, 640, VideoCard.CGA,
                List.of(FloppyType.F360K, FloppyType.F360K), List.of(), List.of(IoPort.COM1), new byte[128],
                () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
        c.machine.insertFloppy(0, new MemoryDisk(FloppyType.F360K.geometry(), Files.readAllBytes(Path.of(System.getProperty("freedos.image"))), true));
        c.machine.insertFloppy(1, new MemoryDisk(FloppyType.F360K.geometry(),
                Files.readAllBytes(Path.of(System.getProperty("software"), "comm.img")), false));
        c.await("Press any key", 60);
        c.press(0x01);
        c.await("A:\\>", 30);
        c.type("b:\rcls\r");
        c.run(40);
    }

    private void run(int ticks) {
        for (int i = 0; i < ticks; i++) {
            c.run(1);
            var sent = c.machine.takeSerial(IoPort.COM1);
            var data = new java.io.ByteArrayOutputStream();
            sent.stream().filter(e -> e.kind() == SerialEvent.Kind.DATA).forEach(e -> data.write(e.value()));
            port.receive(data.toByteArray());
            port.tick(ArchivePort.Kind.COMPUTER, false);
            List<SerialEvent> events = new ArrayList<>();
            events.add(SerialEvent.lines(0, SerialEvent.DSR | SerialEvent.CTS));
            for (byte b : port.takeOutput(48)) {
                events.add(SerialEvent.data(0, b & 0xFF, 12, 3));
            }
            c.machine.receiveSerial(IoPort.COM1, events);
        }
    }

    private void await(String text, int seconds) {
        for (int i = 0; i < seconds * 20 && !c.screen().contains(text); i++) {
            run(1);
        }
        assertTrue(c.screen().contains(text), "no " + text + "\n" + c.screen());
    }

    private void type(String text) {
        for (char each : text.toCharArray()) {
            c.type(String.valueOf(each));
            run(2);
        }
    }

    private static byte[] noise(int size) {
        byte[] content = new byte[size];
        new Random(size).nextBytes(content);
        return content;
    }

    @Test
    void severalFilesComeToTheComputer() throws Exception {
        Map<String, byte[]> files = Map.of("SNAKE.COM", noise(3000), "SNAKE.TXT", noise(200), "EMPTY.DAT", new byte[0]);
        library.publish("SNAKE", "A game", "Ivan", "XT", 1, files, "secret");
        type("comm\r");
        run(60);
        type("\r");
        await("Programs by players: 1", 20);
        type("get snake\r");
        await("Start XFER GET now", 10);
        c.machine.key(0x38);
        c.press(0x13);
        c.machine.key(0xB8);
        run(40);
        type("\r");
        await("Sent.", 90);
        // And back again: what came is what was sent.
        type("put\r");
        type("copy\ra copy\rOlena\rXT\rpass\r");
        for (String file : List.of("SNAKE.COM", "SNAKE.TXT", "EMPTY.DAT")) {
            c.machine.key(0x38);
            c.press(0x1F);
            c.machine.key(0xB8);
            run(20);
            type(file.toLowerCase() + "\r");
            await("Got " + file, 60);
            run(40);
        }
        type("\r");
        await("COPY version 1 is in the archive", 20);
        assertEquals(files.keySet(), library.get("COPY").files().keySet());
        for (var file : files.entrySet()) {
            assertArrayEquals(file.getValue(), library.read(library.get("COPY"), file.getKey()), file.getKey());
        }
    }
}
