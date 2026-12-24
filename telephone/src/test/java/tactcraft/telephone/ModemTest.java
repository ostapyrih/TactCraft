package tactcraft.telephone;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Two modems on lines 1 and 2 of an exchange, where 102 is the second one and 103 is engaged. */
class ModemTest {
    private final Exchange exchange = new Exchange();
    private final Modem[] modems = {new Modem(), new Modem()};
    private final StringBuilder[] heard = {new StringBuilder(), new StringBuilder()};
    private final StringBuilder dialled = new StringBuilder();

    @BeforeEach
    void start() {
        exchange.start();
        exchange.takeOutput();
    }

    private void run(int ticks) {
        for (int i = 0; i < ticks; i++) {
            for (int line = 0; line < 2; line++) {
                int peer = exchange.peer(line);
                modems[line].tick(exchange.isRinging(line), exchange.tone(line), peer < 0 ? null : modems[peer]);
                char key = modems[line].takeDialled();
                exchange.hook(line, modems[line].isOffHook());
                if (key != 0) {
                    exchange.digit(line, key);
                }
                heard[line].append(new String(modems[line].takeOutput(), StandardCharsets.ISO_8859_1));
            }
            decide();
        }
    }

    /** The program at the exchange. */
    private void decide() {
        for (String line : new String(exchange.takeOutput(), StandardCharsets.US_ASCII).split("\r\n")) {
            switch (line) {
                case "OFFHOOK 1" -> tell("TONE 1 DIAL");
                case "OFFHOOK 2" -> {
                    if (exchange.tone(0) == Tone.RINGING) {
                        tell("CONNECT 1 2");
                    }
                }
                case "ONHOOK 1", "ONHOOK 2" -> {
                    dialled.setLength(0);
                    tell("STOP 2");
                }
                default -> {
                    if (line.startsWith("DIGIT 1 ")) {
                        tell("TONE 1 OFF");
                        dialled.append(line.charAt(8));
                        if (dialled.toString().equals("102")) {
                            tell("RING 2\rTONE 1 RINGING");
                        } else if (dialled.toString().equals("103")) {
                            tell("TONE 1 BUSY");
                        }
                    }
                }
            }
        }
    }

    private void tell(String text) { exchange.receive((text + "\r").getBytes(StandardCharsets.US_ASCII)); }

    private void type(int modem, String text) {
        modems[modem].receive(text.getBytes(StandardCharsets.ISO_8859_1));
        run(1);
    }

    private String take(int modem) {
        String text = heard[modem].toString();
        heard[modem].setLength(0);
        return text;
    }

    private void call(String setup) {
        type(1, "ATS0=1" + setup + "\r");
        take(1);
        type(0, "ATDT102\r");
        run(200);
        assertTrue(modems[0].hasCarrier() && modems[1].hasCarrier(), heard[0] + "|" + heard[1]);
    }

    @Test
    void obeysCommands() {
        type(0, "at\r");
        assertEquals("at\r\r\nOK\r\n", take(0));
        type(0, "ATE0\r");
        take(0);
        type(0, "ATS7=30S7?\r");
        assertEquals("\r\n030\r\n\r\nOK\r\n", take(0));
        type(0, "ATV0\r");
        assertEquals("0\r", take(0));
        type(0, "ATV1Y%\r");
        assertEquals("\r\nERROR\r\n", take(0));
        type(0, "ATS99=1\r");
        assertEquals("\r\nERROR\r\n", take(0));
        type(0, "ATxH\b0\r");
        assertEquals("\r\nOK\r\n", take(0));
        type(0, "ATS0=3&W\r");
        Modem copy = new Modem();
        copy.load(modems[0].save());
        assertArrayEquals(modems[0].save(), copy.save());
        copy.receive("ATZ\rATS0?\r".getBytes(StandardCharsets.US_ASCII));
        assertTrue(new String(copy.takeOutput(), StandardCharsets.US_ASCII).contains("003"));
        copy.load(new int[] {1, 2});
        assertTrue(copy.answersCalls());
    }

    @Test
    void callsAndTalks() {
        call("");
        assertTrue(take(0).endsWith("\r\nCONNECT 9600\r\n"));
        assertEquals("\r\nRING\r\n\r\nCONNECT 9600\r\n", take(1));
        byte[] all = new byte[256];
        for (int i = 0; i < 256; i++) {
            all[i] = (byte) i;
        }
        modems[0].receive(all);
        run(10);
        assertEquals(new String(all, StandardCharsets.ISO_8859_1), take(1));
        type(1, "hello");
        run(2);
        assertEquals("hello", take(0));

        // +++ needs its pauses
        type(0, "a+++");
        run(30);
        assertEquals("", take(0));
        type(0, "+++");
        run(30);
        assertEquals("\r\nOK\r\n", take(0));
        type(0, "ATO\r");
        assertTrue(take(0).endsWith("CONNECT 9600\r\n"));
        run(30);
        type(0, "+++");
        run(30);
        type(0, "ATH\r");
        run(3);
        assertFalse(modems[1].isOffHook());
        assertTrue(take(1).endsWith("\r\nNO CARRIER\r\n"));
    }

    @Test
    void slowerModemSetsTheSpeed() {
        call("S37=5");
        assertEquals(1200, modems[0].speed());
        take(0);
        take(1);
        modems[0].receive(new byte[1200]);
        run(100);
        assertEquals(600, take(1).length(), 5);
        assertTrue(modems[0].isReady());
        modems[0].receive(new byte[3500]);
        assertFalse(modems[0].isReady());
    }

    @Test
    void dialsAgainAtOnce() {
        type(0, "ATDT103\r");
        run(100);
        type(0, "ATDT102\r");
        type(0, "x");
        type(0, "ATDT102\r");
        type(1, "ATS0=1\r");
        run(8);
        assertEquals(Tone.DIAL, modems[0].speaker(exchange.tone(0)));
        run(70);
        assertEquals(Tone.CARRIER, modems[1].speaker(Tone.OFF));
        run(150);
        assertTrue(modems[0].hasCarrier());
        assertEquals(Tone.OFF, modems[0].speaker(Tone.OFF));
    }

    @Test
    void saysWhyThereIsNoConnection() {
        type(0, "ATDT103\r");
        run(100);
        assertTrue(take(0).endsWith("\r\nBUSY\r\n"));
        assertFalse(modems[0].isOffHook());
        type(0, "ATS7=10DP102\r");  // nobody answers
        run(120);
        assertTrue(exchange.isRinging(1));
        run(300);
        assertTrue(take(0).endsWith("\r\nNO CARRIER\r\n"));
        run(2);
        assertFalse(exchange.isRinging(1));
        type(0, "ATDT102\r");
        run(40);
        type(0, " ");
        assertTrue(take(0).endsWith("\r\nNO CARRIER\r\n"));
        modems[0].receive("ATDT1\r".getBytes(StandardCharsets.US_ASCII));
        for (int i = 0; i < 130; i++) {
            modems[0].tick(false, Tone.OFF, null);
        }
        assertTrue(new String(modems[0].takeOutput(), StandardCharsets.US_ASCII).endsWith("\r\nNO DIALTONE\r\n"));
    }

    @Test
    void obeysTheProgramThatLeaves() {
        call("");
        modems[1].dataTerminalReady(false);
        assertTrue(modems[1].hasCarrier());
        modems[1].dataTerminalReady(true);
        type(1, "x");
        run(30);
        type(1, "+++");
        run(30);
        type(1, "AT&D2O\r");
        modems[1].dataTerminalReady(false);
        run(3);
        assertFalse(modems[0].isOffHook());
    }
}
