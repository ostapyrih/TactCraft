package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tactcraft.telephone.Exchange;
import tactcraft.telephone.Tone;

/** The PBX program under DOS runs a real exchange. */
class PbxTest {
    private final Exchange exchange = new Exchange(), second = new Exchange();
    private List<IoPort> ports = List.of(IoPort.COM1);
    private Console c;
    private byte[] floppy;

    @BeforeEach
    void boot() throws Exception {
        MemoryDisk dos = new MemoryDisk(FloppyType.F360K.geometry(), Files.readAllBytes(Path.of(System.getProperty("freedos.image"))), true);
        floppy = Files.readAllBytes(Path.of(System.getProperty("software"), "pbx.img"));
        MemoryDisk pbx = new MemoryDisk(FloppyType.F360K.geometry(), floppy, false);
        c = new Console(new Machine(new Machine.Config(Machine.XT_SPEED, 640, VideoCard.CGA,
                List.of(FloppyType.F360K, FloppyType.F360K), List.of(), ports, new byte[128],
                () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15))));
        c.machine.insertFloppy(0, dos);
        c.machine.insertFloppy(1, pbx);
        c.await("Press any key", 60);
        c.press(0x01);
        c.await("A:\\>", 30);
        c.type("b:\rcls\r");
    }

    private void run(int ticks) {
        for (int i = 0; i < ticks; i++) {
            c.run(1);
            for (IoPort port : ports) {
                exchange(port == IoPort.COM1 ? exchange : second, port);
            }
        }
    }

    private void exchange(Exchange exchange, IoPort port) {
        List<Byte> sent = new ArrayList<>();
        for (SerialEvent event : c.machine.takeSerial(port)) {
            if (event.kind() == SerialEvent.Kind.DATA) {
                assertEquals(12, event.divisor());
                sent.add((byte) event.value());
            }
        }
        byte[] bytes = new byte[sent.size()];
        for (int j = 0; j < bytes.length; j++) {
            bytes[j] = sent.get(j);
        }
        exchange.receive(bytes);
        List<SerialEvent> answer = new ArrayList<>();
        for (byte b : exchange.takeOutput()) {
            answer.add(SerialEvent.data(0, b, 12, SerialEvent.FORMAT_8N1));
        }
        c.machine.receiveSerial(port, answer);
    }

    private void type(String text) {
        c.type(text);
        run(30);
    }

    private void hook(int line, boolean off) {
        exchange.hook(line - 1, off);
        run(15);
    }

    private void dial(int line, String number) {
        for (char digit : number.toCharArray()) {
            exchange.digit(line - 1, digit);
            run(8);
        }
        run(15);
    }

    private Tone tone(int line) { return exchange.tone(line - 1); }

    private void see(String text) { assertTrue(c.screen().contains(text), "no \"" + text + "\" in\n" + c.screen()); }

    @Test
    void connectsTelephones() {
        exchange.start();
        type("pbx\r");
        run(60);
        see("The exchange is ready");

        hook(1, true);
        assertEquals(Tone.DIAL, tone(1));
        dial(1, "1");
        assertEquals(Tone.OFF, tone(1));
        dial(1, "02");
        assertEquals(Tone.RINGING, tone(1));
        assertTrue(exchange.isRinging(1));
        see("101 calls 102");
        c.type("li");  // news must not disturb what is being typed
        hook(2, true);
        assertEquals(1, exchange.peer(0));
        see("102 answers");
        see("> li");
        type("st\r");
        see("01    101     talks");
        run(65 * 20);

        hook(3, true);
        dial(3, "102");
        assertEquals(Tone.BUSY, tone(3));
        see("103 calls 102, busy");
        hook(3, false);

        hook(1, false);
        assertEquals(Tone.BUSY, tone(2));
        run(20);
        see("12-24 10:3");
        see("101 -> 102  01:");
        hook(2, false);

        hook(2, true);          // now the other way round, and nobody answers
        dial(2, "101");
        assertTrue(exchange.isRinging(0));
        hook(2, false);
        run(20);
        assertFalse(exchange.isRinging(0));
        see("102 -> 101 no answer");

        hook(5, true);
        dial(5, "9");
        assertEquals(Tone.ERROR, tone(5));
        hook(5, false);

        type("cls\r");
        see("NUM line number");  // unknown, so it explains itself
        type("num 1 200\r");
        type("num 2 20\r");
        see("begins alike");
        type("num 4 7\r");
        type("fwd 200 7\r");
        type("bar 7\r");
        type("save\r");
        run(100);
        see("Saved.");
        type("exit\r");
        run(40);
        type("cls\r");
        type("type pbx.cfg\r");
        run(60);
        see("NUM 04 7");
        see("BAR 7");
        see("FWD 200 7");
        type("cls\r");
        type("type pbx.log\r");
        run(60);
        see("101 -> 102  01:");

        type("cls\r");
        type("pbx 1\r");
        run(60);
        hook(2, true);
        dial(2, "200");
        assertTrue(exchange.isRinging(3));
        assertFalse(exchange.isRinging(0));
        hook(4, true);
        assertEquals(3, exchange.peer(1));
        hook(2, false);
        hook(4, false);
        hook(4, true);
        dial(4, "102");
        assertEquals(Tone.ERROR, tone(4));

        long before = c.executed;
        run(100);
        long perTick = (c.executed - before) / 100;
        assertTrue(perTick < Machine.XT_SPEED / 20 / 10, "nobody calls, but it ran " + perTick);
    }

    private void hookSecond(int line, boolean off) {
        second.hook(line - 1, off);
        run(15);
    }

    /** One computer, two exchanges and a trunk between them: 48 lines. */
    @Test
    void runsTwoExchangesAsOne() throws Exception {
        ports = List.of(IoPort.COM1, IoPort.COM2);
        boot();
        exchange.start();
        second.start();
        type("pbx 12\r");
        run(60);
        assertEquals(2, c.screen().split("The exchange is ready", -1).length - 1, c.screen());

        hook(1, true);
        dial(1, "201");
        see("No trunk between the exchanges");
        assertEquals(Tone.BUSY, tone(1));
        hook(1, false);
        exchange.trunk(true);
        second.trunk(true);
        run(100);  // it writes the news to the log, too
        see("COM2 TRUNK ON");

        hook(1, true);
        dial(1, "202");
        assertEquals(Tone.RINGING, tone(1));
        assertTrue(second.isRinging(1));
        hookSecond(2, true);
        run(20);
        assertEquals(Exchange.LINES, exchange.peer(0));
        assertEquals(1, second.lineOfChannel(0));
        see("202 answers");

        hook(3, true);  // calls inside each exchange go on as before, and a second one over the trunk
        dial(3, "104");
        hook(4, true);
        assertEquals(3, exchange.peer(2));
        hookSecond(24, true);
        for (char digit : "105".toCharArray()) {
            second.digit(23, digit);
            run(15);
        }
        assertTrue(exchange.isRinging(4));
        hook(5, true);
        run(20);
        assertEquals(4, exchange.lineOfChannel(1));
        assertEquals(23, second.lineOfChannel(1));
        type("list 2\r");
        run(60);
        see("48    224     talks");

        hook(1, false);
        run(20);
        assertEquals(Tone.BUSY, second.tone(1));
        assertEquals(-1, second.peer(1));
        see("101 -> 202  00:");
        hookSecond(2, false);

        exchange.trunk(false);
        second.trunk(false);
        run(30);
        assertEquals(Tone.BUSY, second.tone(23));
        assertEquals(Tone.BUSY, tone(5));
        assertEquals(3, exchange.peer(2));

        second.trunk(true);
        exchange.trunk(true);
        hookSecond(24, false);
        hook(5, false);
        hook(6, true);
        dial(6, "210");
        assertTrue(second.isRinging(9));
        exchange.start();  // its power failed for a moment
        run(40);
        assertFalse(second.isRinging(9));
    }

    /** Settings from the time of one exchange give the lines of the second one their numbers. */
    @Test
    void oldSettingsStillWork() throws Exception {
        ports = List.of(IoPort.COM1, IoPort.COM2);
        boot();
        type("pbx\r");
        exchange.start();
        run(60);
        type("num 1 7\r");
        type("save\r");
        run(100);
        type("exit\r");
        run(40);
        type("pbx 21\r");
        second.start();
        exchange.trunk(true);
        second.trunk(true);
        run(120);
        see("exchange at COM2 COM1");
        hookSecond(1, true);  // COM2 comes first now
        second.digit(0, '2');
        run(8);
        for (char digit : "02".toCharArray()) {
            second.digit(0, digit);
            run(15);
        }
        see("7 calls 202");
        type("exit\r");
        run(40);
        c.type("pbx 13\r");
        c.await("no such port", 10);
    }

    @Test
    void busyWhenAllLinksAreInUse() {
        exchange.start();
        type("pbx\r");
        run(60);
        for (int i = 0; i < 9; i++) {
            int from = 2 * i + 1, to = from + 1;
            hook(from, true);
            dial(from, String.valueOf(100 + to));
            hook(to, true);
        }
        assertEquals(14, exchange.peer(15));
        assertEquals(-1, exchange.peer(16));
        see("All links are busy");
        assertEquals(Tone.BUSY, tone(17));
        assertEquals(Tone.BUSY, tone(18));
    }

    /** As it is sold: nothing can be saved, but that must not stop the calls. */
    @Test
    void worksFromAProtectedFloppy() {
        c.machine.insertFloppy(1, new MemoryDisk(FloppyType.F360K.geometry(), floppy, true));
        exchange.start();
        type("pbx\r");
        run(60);
        for (int i = 0; i < 2; i++) {
            hook(1, true);
            dial(1, "102");
            hook(2, true);
            hook(1, false);
            run(100);
            hook(2, false);
        }
        see("101 -> 102  00:0");
        see("protected or full, so there is no PBX.LOG");
        type("save\r");
        run(100);
        see("Cannot write PBX.CFG");
        hook(3, true);
        assertEquals(Tone.DIAL, tone(3));
    }

    /** The disk works while calls come and go; nothing on the line may get lost. */
    @Test
    void hearsTheExchangeWhileItWritesTheLog() {
        c.machine.insertFloppy(1, new MemoryDisk(FloppyType.F360K.geometry(), floppy, true));
        exchange.start();
        type("pbx\r");
        run(60);
        for (int delay = 1; delay <= 40; delay += 3) {
            hook(1, true);
            dial(1, "102");
            hook(2, true);
            exchange.hook(0, false);
            run(delay);
            exchange.hook(1, false);
            run(1);
            exchange.hook(1, true);
            run(100);
            assertEquals(Tone.DIAL, tone(2), "after " + delay + " ticks\n" + c.screen());
            hook(2, false);
        }
    }

    @Test
    void saysWhenThereIsNoExchange() {
        c.type("pbx 2\r");
        c.await("no such port", 10);
        c.type("pbx\r");
        c.await("No answer. Is the exchange connected", 20);
    }

    @Test
    void theSourceOnTheFloppyIsTheProgram() throws Exception {
        String image = new String(Files.readAllBytes(Path.of(System.getProperty("software"), "pbx.img")), StandardCharsets.ISO_8859_1);
        assertTrue(image.contains("PBX: runs a telephone exchange"));
        assertTrue(image.contains("FOR PROGRAMMERS"));
    }
}
