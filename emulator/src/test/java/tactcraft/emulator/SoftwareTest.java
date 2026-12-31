package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import tactcraft.telephone.Exchange;
import tactcraft.telephone.Tone;

/** The programming kit and the office floppy, used the way their README says. */
class SoftwareTest {
    private static final int F2 = 0x3C, F3 = 0x3D, F4 = 0x3E, F5 = 0x3F, F6 = 0x40, F7 = 0x41, ESC = 0x01, UP = 0x48, DOWN = 0x50,
            HOME = 0x47, END = 0x4F, DELETE = 0x53, PAGE_UP = 0x49, PAGE_DOWN = 0x51, CTRL = 0x1D;

    private Console c;

    /** Starts DOS with a writable copy of a floppy in drive B. */
    private void boot(String image, int speed) throws Exception {
        c = new Console(new Machine(new Machine.Config(speed, 640, VideoCard.CGA,
                List.of(FloppyType.F360K, FloppyType.F360K), List.of(), List.of(IoPort.COM1, IoPort.LPT_FIRST), new byte[128],
                () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
        c.machine.insertFloppy(0, disk("freedos.image", ""));
        c.machine.insertFloppy(1, disk("software", image));
        c.await("Press any key", 60);
        c.press(ESC);
        c.await("A:\\>", 30);
        c.type("b:\rcls\r");
        c.await("B:\\>", 10);
    }

    private static MemoryDisk disk(String property, String name) throws Exception {
        return new MemoryDisk(FloppyType.F360K.geometry(), Files.readAllBytes(Path.of(System.getProperty(property), name)), false);
    }

    private void control(int key) {
        c.machine.key(CTRL);
        c.press(key);
        c.machine.key(CTRL | 0x80);
        c.run(5);
    }

    private void keys(int... keys) {
        for (int key : keys) {
            c.press(key);
            c.run(4);
        }
    }

    private void see(String text) { c.await(text, 10); }

    private String row(int row) { return c.screen().split("\n", -1)[row]; }

    /** A terminal at the end of a serial cable shares the prompt. CTTY of FreeDOS never hears its keys. */
    @Test
    void terminalHasThePrompt() throws Exception {
        boot("comm.img", Machine.XT_SPEED);
        Terminal terminal = new Terminal();
        c.machine.receiveSerial(IoPort.COM1, List.of(SerialEvent.lines(0, SerialEvent.CTS | SerialEvent.DSR)));
        c.type("remote com1\r");
        talk(terminal, 40);
        assertTrue(text(terminal).contains("shares this prompt") && text(terminal).contains("B:\\>"), text(terminal));
        type(terminal, 0x12, 0x2E, 0x23, 0x18, 0x39, 0x18, 0x18, 0x0E, 0x25, 0x1C);  // "echo oo", backspace, "k"
        talk(terminal, 20);
        assertTrue(text(terminal).contains("\nok  "), text(terminal));
        type(terminal, 0x48, 0x1C);  // the last command again
        talk(terminal, 20);
        assertTrue(text(terminal).split("\nok  ").length == 3, text(terminal));
        assertTrue(c.screen().contains("ok"), "the computer shows it too");
        c.type("cls\r");
        talk(terminal, 40);
        assertTrue(text(terminal).strip().equals("B:\\>"), text(terminal));
        c.type("remote\r");
        talk(terminal, 20);
        assertTrue(text(terminal).contains("on already"), text(terminal));
    }

    private void type(Terminal terminal, int... keys) {
        for (int key : keys) {
            for (byte character : terminal.key(key)) {
                c.machine.receiveSerial(IoPort.COM1, List.of(SerialEvent.data(0, character, 12, SerialEvent.FORMAT_8N1)));
            }
            talk(terminal, 2);
        }
    }

    private void talk(Terminal terminal, int ticks) {
        for (int i = 0; i < ticks; i++) {
            c.run(1);
            for (SerialEvent event : c.machine.takeSerial(IoPort.COM1)) {
                if (event.kind() == SerialEvent.Kind.DATA) {
                    assertEquals(12, event.divisor());
                    terminal.receive(new byte[] {(byte) event.value()});
                }
            }
        }
    }

    private static String text(Terminal terminal) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 4000; i += 2) {
            text.append((char) (terminal.frame().data()[i] & 0xFF));
        }
        return text.toString().replaceAll("(.{80})", "$1\n").replaceAll(" +\n", "  \n");
    }

    @Test
    void editorWritesAndPrints() throws Exception {
        boot("office.img", Machine.XT_SPEED);
        PrinterLink printer = new PrinterLink();
        printer.set(true, true);
        c.machine.connect(IoPort.LPT_FIRST, printer);

        c.type("edit new.txt\r");
        see("A new file.");
        c.type("one\rtwo\rthree\rfour");
        see("Line 4      Column 5");
        keys(UP, UP, HOME);
        c.type("2: ");
        control(0x15);  // Ctrl+Y cuts two lines
        control(0x15);
        see("Line 2 ");
        assertEquals("four", row(2));
        keys(END);
        c.type("\r");
        control(0x16);  // Ctrl+U
        control(0x16);
        assertEquals("one|four|2: two|three|2: two|three|", String.join("|", List.of(c.screen().split("\n", -1)).subList(1, 8)));
        keys(F3);
        c.type("TWO\r");
        c.run(5);
        see("Line 3      Column 4");
        keys(F4);
        see("Line 5      Column 4");
        keys(F4);
        see("Line 3      Column 4");
        keys(DELETE);
        c.type("\b\b\b");  // a line end is only another letter
        c.type("\b");
        see("Line 2      Column 5");
        assertEquals("fourwo", row(2));
        keys(F2);
        see("Saved.");
        keys(F7);
        see("Printed.");
        StringBuilder printed = new StringBuilder();
        for (int b; (b = printer.poll()) >= 0; ) {
            printed.append((char) b);
        }
        assertEquals("one\r\nfourwo\r\nthree\r\n2: two\r\nthree\r\n\f", printed.toString());
        printer.set(true, false);
        keys(F7);
        c.await("does not answer", 60);

        keys(ESC);
        see("B:\\>");
        c.type("cls\rtype new.txt\r");
        see("2: two");
        assertTrue(c.screen().contains("one\nfourwo\nthree\n2: two\nthree\n"), c.screen());

        c.type("edit letter.txt\r");
        see("Dear");
        control(0x4F);
        see("Line 17 ");
        c.type("x");
        keys(F5);
        see("Save as: letter.txt");
        c.type("\b\b\b\b\b\b\b\b\b\bnew.txt\r");
        see("such a file");
        c.type("n");
        see("letter.txt*");
        keys(ESC);
        see("Save the changes?");
        c.type("n");
        see("B:\\>");
    }

    @Test
    void editorScrollsAndWraps() throws Exception {
        boot("office.img", Machine.XT_SPEED * 4);
        c.type("edit\r");
        see("(no name yet)");
        for (int i = 1; i <= 60; i++) {
            c.type(i + "\r");
        }
        c.run(5);
        see("Line 61 ");
        assertEquals("60", row(22));
        keys(PAGE_UP, PAGE_UP);
        see("Line 17 ");
        assertEquals("17", row(1));
        keys(PAGE_DOWN);
        see("Line 39 ");
        control(0x47);
        see("Line 1 ");
        assertEquals("1", row(1));
        keys(F6);
        see("Wrap");
        c.type("The quick brown fox jumps over the lazy dog and then it goes on to jump over the moon ");
        c.run(5);
        see("Line 2 ");
        assertEquals("The quick brown fox jumps over the lazy dog and then it goes on to jump", row(1));
        assertEquals("over the moon 1", row(2));
        keys(F6, END);
        c.type("0123456789".repeat(8));
        c.run(5);
        see("Column 96");
        assertTrue(row(2).endsWith("789"), row(2));
        assertEquals("", row(3));  // everything has moved to the left
        keys(HOME);
        see("Column 1\n");
        assertTrue(row(2).startsWith("over the moon 1012"), row(2));
        keys(F2);
        see("Save as:");
        c.type("a.txt\r");
        see("Saved.");
        keys(ESC);
        see("B:\\>");
    }

    /** Everything on the floppy assembles, and SWITCH runs a real exchange. */
    @Test
    void programmingKitBuildsPrograms() throws Exception {
        boot("dev.img", Machine.XT_SPEED * 8);
        c.type("build hello\r");
        c.await("hello.com is ready", 60);
        c.type("hello\r");
        see("Hello from my own program!");
        c.type("cls\rbuild guess\r");
        c.await("guess.com is ready", 120);
        c.type("guess\r");
        see("Your guess:");
        for (int low = 1, high = 99; !c.screen().contains("That is it!"); ) {
            int guess = (low + high) / 2;
            c.type(guess + "\r");
            c.run(20);
            String[] lines = c.screen().strip().split("\n");
            boolean tooLow = lines[lines.length - 2].equals("Too low.");
            low = tooLow ? guess + 1 : low;
            high = tooLow ? high : guess - 1;
            assertTrue(low <= high || c.screen().contains("That is it!"), c.screen());
        }
        c.type("cls\rbuild nothing\r");
        see("There is no nothing.asm");
        c.type("cls\rbuild switch\r");
        c.await("switch.com is ready", 300);
        runsAnExchange("switch");
    }

    /** The same in BASIC, on an XT. */
    @Test
    void basicRunsAnExchange() throws Exception {
        boot("dev.img", Machine.XT_SPEED);
        runsAnExchange("basic switch");
    }

    private void runsAnExchange(String program) throws Exception {
        Exchange exchange = new Exchange();
        exchange.start();
        c.type(program + "\r");
        run(exchange, 200);
        exchange.hook(0, true);
        run(exchange, 10);
        assertEquals(Tone.DIAL, exchange.tone(0));
        exchange.digit(0, '1');
        run(exchange, 10);
        assertEquals(Tone.OFF, exchange.tone(0));
        exchange.digit(0, '7');
        run(exchange, 10);
        assertTrue(exchange.isRinging(16));
        assertEquals(Tone.RINGING, exchange.tone(0));
        exchange.hook(16, true);
        run(exchange, 10);
        assertEquals(16, exchange.peer(0));
        exchange.hook(2, true);
        run(exchange, 10);
        exchange.digit(2, '0');
        exchange.digit(2, '1');
        run(exchange, 20);
        assertEquals(Tone.BUSY, exchange.tone(2));
        exchange.hook(0, false);
        run(exchange, 10);
        assertEquals(Tone.BUSY, exchange.tone(16));
        exchange.hook(16, false);
        exchange.hook(2, false);
        run(exchange, 10);
        exchange.hook(2, true);
        run(exchange, 10);
        exchange.digit(2, '0');
        exchange.digit(2, '1');
        run(exchange, 20);
        assertTrue(exchange.isRinging(0));
        exchange.hook(2, false);
        run(exchange, 10);
        assertFalse(exchange.isRinging(0));
        keys(ESC);
        see("B:\\>");
    }

    private void run(Exchange exchange, int ticks) {
        for (int i = 0; i < ticks; i++) {
            c.run(1);
            for (SerialEvent event : c.machine.takeSerial(IoPort.COM1)) {
                if (event.kind() == SerialEvent.Kind.DATA) {
                    exchange.receive(new byte[] {(byte) event.value()});
                }
            }
            List<SerialEvent> answer = new ArrayList<>();
            for (byte b : exchange.takeOutput()) {
                answer.add(SerialEvent.data(0, b, 12, SerialEvent.FORMAT_8N1));
            }
            c.machine.receiveSerial(IoPort.COM1, answer);
        }
    }
}
