package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import java.util.function.UnaryOperator;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class PortsTest {
    private static final int DATA = 0, IER = 1, IIR = 2, LCR = 3, MCR = 4, LSR = 5, MSR = 6;

    private static SerialPort port(int divisor, int format) {
        SerialPort port = new SerialPort(IoPort.COM1);
        port.write(LCR, 0x80, 0);
        port.write(DATA, divisor & 0xFF, 0);
        port.write(IER, divisor >> 8, 0);
        port.write(LCR, format, 0);
        port.takeSent(0);
        return port;
    }

    /** What the receiver gets for one character. */
    private static List<int[]> transfer(int value, SerialPort from, SerialPort to) {
        from.write(DATA, value, 0);
        from.run(1_000_000);
        to.receive(from.takeSent(0), 0);
        List<int[]> received = new ArrayList<>();
        while (to.nextEvent() != Card.NEVER) {
            to.run(to.nextEvent());
            int status = to.read(LSR, 0);
            received.add(new int[] {to.read(DATA, 0), status});
        }
        return received;
    }

    @Test
    void charactersTakeTheirTime() {
        // 9600 baud, 8N1: 960 characters per second
        assertEquals(Pit8253.FREQUENCY / 960.0, SerialPort.duration(12, 3), 1);
        // 300 baud, 7E2: eleven bits
        assertEquals(Pit8253.FREQUENCY * 11 / 300.0, SerialPort.duration(384, 0x1E), 1);
        SerialPort port = port(12, 3);
        port.write(DATA, 'A', 100);
        assertEquals(0x20, port.read(LSR, 100) & 0x60, "the holding register is free again, the line is not");
        port.write(DATA, 'B', 100);
        assertEquals(0, port.read(LSR, 100) & 0x60);
        long first = port.nextEvent();
        assertEquals(100 + SerialPort.duration(12, 3), first);
        port.run(first);
        port.run(port.nextEvent());
        assertEquals(0x60, port.read(LSR, 0) & 0x60);
        assertEquals(List.of((int) 'A', (int) 'B'), port.takeSent(0).stream().map(SerialEvent::value).toList());
    }

    @Test
    void sameSettingsUnderstandEachOther() {
        for (int format = 0; format < 0x40; format++) {
            int value = 0xA5 & 0xFF >> 3 - (format & 3);
            var got = transfer(0xA5, port(96, format), port(96, format));
            assertEquals(1, got.size());
            assertArrayEquals(new int[] {value, 0x61}, got.getFirst());
        }
    }

    @Test
    void otherSettingsGetGarbage() {
        assertTrue(transfer(0x55, port(12, 3), port(48, 3)).stream().noneMatch(c -> c[0] == 0x55 && c[1] == 0x61));
        assertTrue(transfer('A', port(48, 3), port(12, 3)).size() > 1, "a slow character looks like several");
        // Seven bits with even parity read as eight bits: the parity becomes the top bit.
        assertArrayEquals(new int[] {'C' | 0x80, 0x61}, transfer('C', port(12, 0x1A), port(12, 3)).getFirst());
        // Odd against even parity.
        assertEquals(0x65, transfer('C', port(12, 0x1A), port(12, 0x0A)).getFirst()[1]);
    }

    @Test
    void lateReadersLoseCharacters() {
        SerialPort port = port(12, 3);
        port.receive(List.of(SerialEvent.data(0, 'A', 12, 3), SerialEvent.data(0, 'B', 12, 3)), 0);
        port.run(SerialPort.duration(12, 3));
        assertEquals(0x61, port.read(LSR, 0), "characters keep their distance");
        port.run(1_000_000);
        assertEquals(0x63, port.read(LSR, 0), "overrun");
        assertEquals('B', port.read(DATA, 0));
        assertEquals(0x60, port.read(LSR, 0), "reading clears errors");
    }

    @Test
    void interruptsHavePriorities() {
        SerialPort port = port(12, 3);
        port.write(IER, 0xF, 0);
        assertFalse(port.isInterrupting(), "OUT2 is off");
        port.write(MCR, 8, 0);
        assertTrue(port.isInterrupting());
        port.receive(List.of(SerialEvent.lines(0, SerialEvent.CTS), SerialEvent.data(0, 'A', 12, 3)), 0);
        port.run(1_000_000);
        assertEquals(4, port.read(IIR, 0));
        assertEquals('A', port.read(DATA, 0));
        assertEquals(2, port.read(IIR, 0), "transmitter empty");
        assertEquals(0, port.read(IIR, 0), "modem lines");
        assertEquals(0x11, port.read(MSR, 0));
        assertEquals(1, port.read(IIR, 0));
        assertFalse(port.isInterrupting());
    }

    @Test
    void loopbackAndBreak() {
        SerialPort port = port(12, 3);
        port.write(MCR, 0x1A, 0);
        assertEquals(0x90, port.read(MSR, 0) & 0xF0, "the classic test for a UART");
        port.write(DATA, 0x42, 0);
        port.run(1_000_000);
        assertEquals(0x42, port.read(DATA, 0));
        assertTrue(port.takeSent(0).stream().noneMatch(e -> e.kind() == SerialEvent.Kind.DATA));

        SerialPort from = port(12, 3), to = port(12, 3);
        from.write(LCR, 0x43, 0);
        to.receive(from.takeSent(0).stream().map(SerialEvent::crossed).toList(), 0);
        to.run(1_000_000);
        assertEquals(0x79, to.read(LSR, 0), "break");
    }

    @Test
    void savesCharactersOnTheirWay() throws IOException {
        SerialPort port = port(12, 3);
        port.write(DATA, 'X', 0);
        port.receive(List.of(SerialEvent.data(0, 'Y', 12, 3)), 0);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        port.save(new DataOutputStream(out));
        SerialPort copy = new SerialPort(IoPort.COM1);
        copy.load(new DataInputStream(new ByteArrayInputStream(out.toByteArray())));
        copy.run(1_000_000);
        assertEquals('Y', copy.read(DATA, 0));
        assertEquals('X', copy.takeSent(0).getFirst().value());
    }

    // ---- Whole computers ----

    private static Console computer(IoPort... ports) throws IOException {
        Machine.Config c = Console.config(Machine.XT_SPEED, FloppyType.F360K,
                List.of(MemoryDisk.blank(DiskGeometry.HARD_DISK_20MB)), new byte[128]);
        Console console = new Console(new Machine(new Machine.Config(c.instructionsPerSecond(), c.ramKib(), c.video(),
                c.floppyDrives(), c.hardDisks(), List.of(ports), c.cmos(), c.clock())));
        byte[] setup = Files.readAllBytes(Path.of(System.getProperty("freedos.image")));
        console.machine.insertFloppy(0, new MemoryDisk(FloppyType.F360K.geometry(), setup, true));
        return console;
    }

    /** Leaves the installer for the command line. */
    private static void prompt(Console c) {
        c.await("Press any key", 60);
        c.run(10);  // DOS begins to wait for the key only after this text
        c.machine.key(0x1D);
        c.press(0x2E);
        c.machine.key(0x9D);
        c.run(40);
        if (!c.screen().stripTrailing().endsWith("A:\\>")) {
            c.type("y");
        }
        c.await("A:\\>", 10);
        c.type("cls\r");
        c.run(10);
    }

    @Test
    void biosListsThePortsThatAreFitted() throws IOException {
        Console none = computer();
        none.await("Press F8", 10);
        assertFalse(none.screen().contains("COM") || none.screen().contains("LPT"), none.screen());
        Console some = computer(IoPort.LPT_FIRST, IoPort.COM2, IoPort.COM1);
        some.await("Press F8", 10);
        assertTrue(some.screen().contains("COM1 COM2"), some.screen());
        assertTrue(some.screen().contains("LPT1"), some.screen());
    }

    private static void exchange(Console a, Console b, int ticks) {
        for (int i = 0; i < ticks; i++) {
            a.run(1);
            b.run(1);
            var fromA = a.machine.takeSerial(IoPort.COM1).stream().map(SerialEvent::crossed).toList();
            var fromB = b.machine.takeSerial(IoPort.COM1).stream().map(SerialEvent::crossed).toList();
            a.machine.receiveSerial(IoPort.COM1, fromB);
            b.machine.receiveSerial(IoPort.COM1, fromA);
        }
    }

    /** Two whole computers and a null modem cable: first plain DOS sends, then people chat with TERM. */
    @Test
    void computersTalkOverACable() throws IOException {
        Console a = computer(IoPort.COM1), b = computer(IoPort.COM1);
        prompt(a);
        prompt(b);
        b.type("term\r");
        b.await("connected to COM1", 10);
        exchange(a, b, 2);
        a.type("term\r");
        a.await("connected to COM1", 10);
        a.type("Hello, B!\r");
        exchange(a, b, 10);
        assertTrue(b.screen().contains("\nHello, B!"), b.screen());
        b.type("Hi.\r");
        exchange(a, b, 10);
        assertTrue(a.screen().contains("\nHi."), a.screen());
        long before = a.executed;
        a.run(100);
        assertTrue(a.executed - before < 100 * Machine.XT_SPEED / 20 / 4, "waiting should cost little");
        a.press(1);
        b.press(1);
        a.type("term 2\r");
        a.await("no such port", 10);
    }

    @Test
    void dosSendsToThePort() throws IOException {
        Console a = computer(IoPort.COM1);
        prompt(a);
        a.machine.receiveSerial(IoPort.COM1, List.of(SerialEvent.lines(0, SerialEvent.DSR | SerialEvent.CTS)));
        a.type("echo over the wire>com1\r");
        a.run(20);
        assertEquals("over the wire\r\n", text(a.machine.takeSerial(IoPort.COM1)));
    }

    /** Copies a real file from the installer floppy to the disk in the other computer, over a line that makes errors. */
    @Test
    void xferCopiesAFileOverABadLine() throws IOException {
        Console a = computer(IoPort.COM1), b = computer(IoPort.COM1);
        prompt(a);
        prompt(b);
        MemoryDisk target = new MemoryDisk(FloppyType.F360K.geometry(), Files.readAllBytes(Path.of(System.getProperty("freedos.image"))), false);
        b.machine.insertFloppy(0, target);
        b.run(60);
        byte[] original = file(target.image(), "XCOPY   EXE");
        assertEquals(22685, original.length);
        b.type("del xcopy.exe\r");
        b.run(60);
        assertNull(file(target.image(), "XCOPY   EXE"));
        b.type("xfer get\r");
        b.await("Ready to receive", 10);
        a.type("xfer send a:\\xcopy.exe\r");
        Random random = new Random(1);
        UnaryOperator<SerialEvent> noise = e -> e.kind() == SerialEvent.Kind.DATA && random.nextInt(3000) == 0
                    ? SerialEvent.data(e.offset(), e.value() ^ 4, e.divisor(), e.format()) : e;
        int ticks;
        for (ticks = 0; ticks < 20 * 300 && !(a.screen().contains("Done.") && b.screen().contains("Done.")); ticks++) {
            exchange(a, b, noise);
        }
        assertTrue(a.screen().contains("Done.") && b.screen().contains("Done."), a.screen() + b.screen());
        assertTrue(ticks < 20 * 90, "took " + ticks / 20 + " s");
        b.run(60);
        assertArrayEquals(original, file(target.image(), "XCOPY   EXE"));
    }

    /** The receiver chooses the directory and the name. */
    @Test
    void xferPutsTheFileWhereItIsWanted() throws IOException {
        Console a = computer(IoPort.COM1), b = computer(IoPort.COM1);
        prompt(a);
        prompt(b);
        MemoryDisk target = new MemoryDisk(FloppyType.F360K.geometry(), Files.readAllBytes(Path.of(System.getProperty("freedos.image"))), false);
        b.machine.insertFloppy(0, target);
        String program = new String(file(target.image(), "TERM    COM"), StandardCharsets.ISO_8859_1);
        int copies = 1;
        b.type("del xcopy.exe\rmd in\rmd in\\sub\r");
        b.run(100);
        // what is typed, where the file should be
        String[][] cases = {{"in", "in\\term.com"}, {"a:\\in\\sub\\ 1", "in\\sub\\term.com"}, {"in\\new.com", "in\\new.com"},
                {"a:\\ /n", ""}, {"other.com", "other.com"}, {"1", ""}};
        for (String[] test : cases) {
            boolean taken = test[1].isEmpty();  // the root has one, so it asks or gives up
            b.type("cls\rxfer get " + test[0] + "\r");
            b.await("Ready to receive", 10);
            a.type("cls\rxfer send term.com\r");
            String end = !taken ? "Done." : test[0].contains("/n") ? "already" : "Overwrite";
            for (int i = 0; i < 20 * 60 && !b.screen().contains(end); i++) {
                exchange(a, b, e -> e);
            }
            assertTrue(b.screen().contains(end), test[0] + "\n" + b.screen());
            if (end.equals("Overwrite")) {
                b.type("n");
            }
            for (int i = 0; i < 60; i++) {
                exchange(a, b, e -> e);
            }
            if (!taken) {
                assertEquals(++copies, new String(target.image(), StandardCharsets.ISO_8859_1).split(java.util.regex.Pattern.quote(program), -1).length - 1);
                b.type("cls\r");
                b.run(20);
                b.type("if exist ");
                b.run(20);
                b.type(test[1]);
                b.run(20);
                b.type(" echo yes\r");
                b.await("\nyes", 20);
            }
        }
        b.type("cls\rxfer get nowhere\\new.com\r");
        b.await("no such directory", 10);
        b.type("cls\rxfer get nowhere\\\r");
        b.await("no such directory", 10);
        b.type("cls\rxfer get in\\sub 9\r");
        b.await("WHERE is a drive", 10);
    }

    /** Reads a file in the root directory of a 360 KB floppy, or returns null. */
    private static byte[] file(byte[] image, String name) {
        final int fat = 512, root = 5 * 512, data = 12 * 512, cluster = 1024;
        for (int entry = root; entry < data; entry += 32) {
            if (new String(image, entry, 11, StandardCharsets.ISO_8859_1).equals(name)) {
                int size = (image[entry + 28] & 0xFF) | (image[entry + 29] & 0xFF) << 8 | (image[entry + 30] & 0xFF) << 16;
                int next = (image[entry + 26] & 0xFF) | (image[entry + 27] & 0xFF) << 8;
                byte[] content = new byte[size];
                for (int done = 0; done < size; done += cluster) {
                    System.arraycopy(image, data + (next - 2) * cluster, content, done, Math.min(cluster, size - done));
                    int pair = (image[fat + next * 3 / 2] & 0xFF) | (image[fat + next * 3 / 2 + 1] & 0xFF) << 8;
                    next = (next & 1) == 0 ? pair & 0xFFF : pair >> 4;
                }
                return content;
            }
        }
        return null;
    }

    private static void exchange(Console a, Console b, UnaryOperator<SerialEvent> line) {
        a.run(1);
        b.run(1);
        var fromA = a.machine.takeSerial(IoPort.COM1).stream().map(SerialEvent::crossed).map(line).toList();
        var fromB = b.machine.takeSerial(IoPort.COM1).stream().map(SerialEvent::crossed).map(line).toList();
        a.machine.receiveSerial(IoPort.COM1, fromB);
        b.machine.receiveSerial(IoPort.COM1, fromA);
    }

    private static String text(List<SerialEvent> events) {
        StringBuilder text = new StringBuilder();
        events.stream().filter(e -> e.kind() == SerialEvent.Kind.DATA).forEach(e -> text.append((char) e.value()));
        return text.toString();
    }

    /** Boot sector: at 9600 baud an interrupt handler returns every character plus one; the CPU sleeps otherwise. */
    private static final String ECHO = "fa31c08ed88ed0bc0070c70630003f7ca33200bafb03b080eebaf803b00cee4230c0eebafb03b003eebaf903b001eebafc03b00beee42124efe621fbf4ebfd5052baf803ecfec0eeb020e6205a58cf";

    @Test
    void interruptsLoseNothingAtFullSpeed() throws IOException {
        Console c = computer(IoPort.LPT_FIRST, IoPort.COM1);
        MemoryDisk boot = MemoryDisk.blank(FloppyType.F360K.geometry());
        byte[] code = HexFormat.of().parseHex(ECHO);
        System.arraycopy(code, 0, boot.image(), 0, code.length);
        boot.image()[510] = 0x55;
        boot.image()[511] = (byte) 0xAA;
        c.machine.insertFloppy(0, boot);
        c.run(200);
        c.machine.takeSerial(IoPort.COM1);
        StringBuilder answer = new StringBuilder();
        List<SerialEvent> burst = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            burst.add(SerialEvent.data(0, i % 200, 12, SerialEvent.FORMAT_8N1));
        }
        c.machine.receiveSerial(IoPort.COM1, burst);
        long before = c.executed;
        for (int i = 0; i < 12; i++) {
            c.run(1);
            answer.append(text(c.machine.takeSerial(IoPort.COM1)));
        }
        assertEquals(500, answer.length());
        for (int i = 0; i < 500; i++) {
            assertEquals(i % 200 + 1, answer.charAt(i));
        }
        assertTrue(c.executed - before < 500 * 25, "it should sleep between characters: " + (c.executed - before));
    }

    /** A printer that takes a while for each character, on the port that programs watch themselves. */
    @Test
    void dosPrints() throws IOException {
        Console c = computer(IoPort.LPT_FIRST);
        StringBuilder paper = new StringBuilder();
        c.machine.connect(IoPort.LPT_FIRST, new ParallelDevice() {
            private boolean strobe;
            private long busyUntil;

            @Override
            public void write(int data, int control, long now) {
                if ((control & STROBE) != 0 && !strobe) {
                    assertTrue(now >= busyUntil, "did not wait");
                    paper.append((char) data);
                    busyUntil = now + Pit8253.FREQUENCY / 100;
                }
                strobe = (control & STROBE) != 0;
            }

            @Override
            public int status(long now) { return NO_ERROR | SELECTED | NO_ACK | (now >= busyUntil ? READY : 0); }
        });
        prompt(c);
        c.type("echo on paper>lpt1\r");
        c.run(20);
        assertEquals("on paper\r\n", paper.toString());
    }
}
