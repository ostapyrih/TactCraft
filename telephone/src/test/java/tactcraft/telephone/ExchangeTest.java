package tactcraft.telephone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ExchangeTest {
    private final Exchange exchange = new Exchange();

    @BeforeEach
    void powerOn() {
        exchange.start();
        assertEquals("READY 24 8", answer());
    }

    private String answer() {
        return new String(exchange.takeOutput(), StandardCharsets.US_ASCII).trim().replace("\r\n", "|");
    }

    private String ask(String command) {
        exchange.receive((command + "\r\n").getBytes(StandardCharsets.US_ASCII));
        return answer();
    }

    @Test
    void joinsTwoLinesOnlyWhenTold() {
        exchange.hook(0, true);
        exchange.hook(0, true);
        assertEquals("OFFHOOK 1", answer());
        assertEquals(Tone.OFF, exchange.tone(0));
        assertEquals("OK", ask("tone 1 dial"));
        assertEquals(Tone.DIAL, exchange.tone(0));
        exchange.digit(0, '7');
        exchange.digit(5, '7');  // its handset lies in the cradle
        assertEquals("DIGIT 1 7", answer());

        assertEquals("OK", ask("RING 7"));
        assertTrue(exchange.isRinging(6));
        assertEquals("ERR ONHOOK", ask("CONNECT 1 7"));
        exchange.hook(6, true);
        assertFalse(exchange.isRinging(6));
        assertEquals("OFFHOOK 7", answer());
        assertEquals("OK", ask("CONNECT 1 7"));
        assertEquals(6, exchange.peer(0));
        assertEquals(0, exchange.peer(6));
        assertEquals(Tone.OFF, exchange.tone(0));
        assertEquals("LINE 1 CONNECTED 7|LINE 7 CONNECTED 1|OK", ask("STATUS"));

        exchange.hook(6, false);
        assertEquals("ONHOOK 7", answer());
        assertEquals(-1, exchange.peer(0));
    }

    @Test
    void hasEightLinks() {
        for (int line = 0; line < 18; line++) {
            exchange.hook(line, true);
        }
        answer();
        for (int i = 0; i < 8; i++) {
            assertEquals("OK", ask("CONNECT " + (2 * i + 1) + " " + (2 * i + 2)));
        }
        assertEquals("ERR LINKS", ask("CONNECT 17 18"));
        assertEquals("ERR CONNECTED", ask("CONNECT 17 1"));
        assertEquals("OK", ask("RELEASE 4"));
        assertEquals("OK", ask("CONNECT 17 18"));
    }

    @Test
    void trunkCarriesCalls() {
        exchange.hook(2, true);
        answer();
        assertEquals("ERR TRUNK", ask("CONNECT 3 T1"));
        exchange.trunk(true);
        assertEquals("TRUNK ON", answer());
        assertEquals("ERR LINE", ask("CONNECT T1 3"));
        assertEquals("ERR LINE", ask("CONNECT 3 T9"));
        assertEquals("ERR LINE", ask("RING T1"));
        assertEquals("ERR LINE", ask("TONE T1 DIAL"));
        assertEquals("OK", ask("CONNECT 3 T2"));
        assertEquals(2, exchange.lineOfChannel(1));
        assertEquals("LINE 3 CONNECTED T2|OK", ask("STATUS"));
        exchange.hook(4, true);
        answer();
        assertEquals("ERR CONNECTED", ask("CONNECT 5 T2"));
        exchange.trunk(false);
        assertEquals(-1, exchange.peer(2));
        assertEquals("TRUNK OFF", answer());
    }

    @Test
    void refusesNonsense() {
        for (String line : new String[] {"RING", "RING 0", "RING 25", "RING -1", "RING 1 2", "CONNECT 1 1", "CONNECT 1", "TONE 99 BUSY"}) {
            assertEquals("ERR LINE", ask(line), line);
        }
        assertEquals("ERR COMMAND", ask("DANCE"));
        assertEquals("", ask("   \r\n".trim()));
        exchange.hook(0, true);
        answer();
        assertEquals("ERR TONE", ask("TONE 1 LOUD"));
        assertEquals("ERR OFFHOOK", ask("RING 1"));
        ask("X".repeat(10_000));
        assertEquals("READY 24 8|OFFHOOK 1|OK", ask("RESET"));
    }

    @Test
    void forgetsWhatNobodyReads() {
        for (int i = 0; i < 100_000; i++) {
            exchange.hook(0, i % 2 == 0);
        }
        assertTrue(exchange.takeOutput().length <= 4096);
        exchange.hook(1, true);
        assertEquals("OFFHOOK 2", answer());
    }

    @Test
    void tonesHaveRhythm() {
        assertTrue(Tone.DIAL.sounds(12.7));
        assertTrue(Tone.BUSY.sounds(1.2));
        assertFalse(Tone.BUSY.sounds(1.7));
        assertFalse(Tone.OFF.sounds(0));
    }
}
