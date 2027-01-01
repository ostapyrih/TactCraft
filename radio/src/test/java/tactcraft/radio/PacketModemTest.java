package tactcraft.radio;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;
import tactcraft.radio.PacketModem.Activity;
import tactcraft.radio.PacketModem.Settings;

class PacketModemTest {
    private final Ether ether = new Ether(new FlatWorld(), 10, 10, 1);
    private final SplittableRandom random = new SplittableRandom(5);
    private final List<PacketModem> modems = new ArrayList<>();
    private long time;

    private PacketModem modem(double x, boolean antenna) {
        PacketModem modem = new PacketModem(ether, ether.addSite(new Point(x, FlatWorld.GROUND + 10, 0)),
                antenna ? Antenna.whip(2, 145) : null, 5, Settings.DEFAULT, false, random.split());
        modems.add(modem);
        output(modem);
        return modem;
    }

    private void run(double seconds) {
        for (long end = time + (long) (seconds * 1e6); time < end; ) {
            time += PacketModem.STEP;
            ether.advance(time);
            modems.forEach(PacketModem::run);
        }
    }

    private static void type(PacketModem modem, String text) { modem.receive(text.getBytes(StandardCharsets.ISO_8859_1)); }

    private static String output(PacketModem modem) { return new String(modem.takeOutput(), StandardCharsets.ISO_8859_1); }

    @Test
    void peopleTalkInConverseMode() {
        PacketModem a = modem(0, true), b = modem(500, true);
        type(a, "mycall ur5abc-2\rconv\r");
        type(b, "conv\r");
        output(b);
        type(a, "Hello\r");
        run(5);
        assertEquals("UR5ABC-2>CQ:Hello\r\n", output(b));
        assertEquals("UR5ABC-2", a.settings().call());
        type(b, "\u0003mon off\r");
        output(b);
        type(a, "Again\r");
        run(5);
        assertEquals("", output(b));
    }

    /** Whenever the next line comes, also just before or after the end of the last one. */
    @Test
    void textMayComeAtAnyMoment() {
        PacketModem a = modem(0, true), b = modem(500, true);
        type(a, "baud 9600\rconv\r");
        type(b, "baud 9600\rconv\r");
        output(b);
        for (int i = 0; i < 300; i++) {
            type(a, "x".repeat(i % 37 + 1) + "\r");
            run(0.3 + i % 23 * 0.01);
        }
        run(5);
        assertEquals(300, output(b).lines().count());
    }

    @Test
    void settingsMustMatchAndBeValid() {
        PacketModem a = modem(0, true), b = modem(500, true);
        type(a, "freq 143\r");
        assertTrue(output(a).contains("?BAD"));
        type(a, "freq abc\r");
        assertTrue(output(a).contains("?BAD"));
        type(a, "freq 145,5\rconv\r");
        assertEquals(145.5, a.settings().mhz());
        type(b, "mon on\r");
        output(b);
        type(a, "one\r");
        run(5);
        assertEquals("", output(b), "other frequency");
        type(b, "f 145.5\rbaud 9600\r");
        output(b);
        type(a, "two\r");
        run(5);
        assertEquals("", output(b), "other speed");
        type(a, "\u0003b 9600\rconv\r");
        type(a, "three\r");
        run(5);
        assertTrue(output(b).contains(":three"));
    }

    @Test
    void kissPassesAnyByteAndEnds() {
        PacketModem a = modem(0, true), b = modem(500, true);
        for (PacketModem m : modems) {
            type(m, "\u00c0\u0003KISS ON\rRESTART\r");
            output(m);
        }
        String data = "0123456789abcdef\u00db\u00c0\u00dd\u00dc";
        String escaped = "\u00c0\0" + "0123456789abcdef\u00db\u00dd\u00db\u00dc\u00dd\u00dc" + "\u00c0";
        assertNotEquals(data, escaped);
        type(a, escaped);
        run(5);
        assertEquals(escaped, output(b));
        type(b, "\u00c0\u00ff\u00c0");
        type(b, "disp\r");
        assertTrue(output(b).contains("144.800"));
    }

    /** Both have a queue at the same moment; listening before talking keeps most packets whole. */
    @Test
    void sharesTheChannel() {
        PacketModem a = modem(0, true), b = modem(300, true), c = modem(150, true);
        type(c, "mon on\r");
        output(c);
        type(a, "conv\r");
        type(b, "conv\r");
        int sent = 0;
        for (int i = 0; i < 40; i++) {
            type(a, "from a " + i + "\r");
            type(b, "from b " + i + "\r");
            sent += 2;
            run(8);
        }
        long arrived = output(c).lines().filter(l -> l.contains(">CQ:from")).count();
        assertTrue(arrived > sent * 0.8, arrived + " of " + sent);
    }

    @Test
    void burstsStayTogether() {
        PacketModem a = modem(0, true), b = modem(300, true);
        type(b, "mon on\rconv\r");
        output(b);
        type(a, "conv\r");
        for (int i = 0; i < 8; i++) {
            type(a, "x".repeat(150) + "\r");
        }
        double seconds = 0;
        while (a.activity() != Activity.TRANSMITTING) {
            run(0.01);
        }
        run(0.5);
        assertEquals(Activity.RECEIVING, b.activity());
        while (a.activity() == Activity.TRANSMITTING) {
            run(0.01);
            seconds += 0.01;
        }
        assertEquals(8 * 170 * 8 / 1200.0 - 0.2, seconds, 0.1);
        assertEquals(8, output(b).lines().count());
        assertEquals(Activity.IDLE, a.activity());
    }

    @Test
    void sayWhenThereIsNoAntenna() {
        PacketModem a = modem(0, false);
        type(a, "conv\r");
        output(a);
        type(a, "hi\r");
        assertTrue(output(a).contains("no antenna"));
        run(1);
        a.remove();
    }
}
