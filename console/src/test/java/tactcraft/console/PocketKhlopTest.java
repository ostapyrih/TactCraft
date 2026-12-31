package tactcraft.console;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import org.junit.jupiter.api.Test;

class PocketKhlopTest {
    private static byte[] file(String game) throws IOException {
        try (InputStream in = PocketRom.class.getResourceAsStream("/tactcraft/cartridge/pocket_" + game + ".gb")) {
            return in.readAllBytes();
        }
    }

    private static PocketKhlop console(String game, int chance) throws IOException { return new PocketKhlop(PocketRom.of(file(game)), chance); }

    private static String text(PocketKhlop console) {
        StringBuilder text = new StringBuilder();
        for (int y = 0; y < 18; y++) {
            for (int x = 0; x < 20; x++) {
                int tile = console.look(0x9800 + y * 32 + x);
                text.append(tile >= 32 && tile < 127 ? (char) tile : '#');
            }
            text.append('\n');
        }
        return text.toString();
    }

    private static void run(PocketKhlop console, int buttons, int frames) {
        for (int i = 0; i < frames; i++) {
            console.frame(buttons);
        }
    }

    private static void run(PocketKhlop first, int firstButtons, PocketKhlop second, int secondButtons, int frames) {
        for (int i = 0; i < frames; i++) {
            PocketKhlop.frame(first, firstButtons, second, secondButtons);
        }
    }

    /** Both have chosen to play with a cable. */
    private static PocketKhlop[] connected(String game, int down) throws IOException {
        PocketKhlop a = console(game, 7), b = console(game, 7);
        run(a, 0, b, 0, 130);
        for (int i = 0; i < down; i++) {
            run(a, PocketKhlop.DOWN, b, 0, 3);
            run(a, 0, b, 0, 3);
        }
        run(a, PocketKhlop.A, b, 0, 3);
        run(a, 0, b, 0, 5);  // until the screen has been cleared
        assertTrue(text(a).contains("Waiting"));
        for (int i = 0; i < down; i++) {
            run(a, 0, b, PocketKhlop.DOWN, 3);
            run(a, 0, b, 0, 3);
        }
        run(a, 0, b, PocketKhlop.A, 3);
        run(a, 0, b, 0, 90);
        return new PocketKhlop[] {a, b};
    }

    @Test
    void namesItselfThenPlays() throws IOException {
        PocketKhlop console = console("snake", 0);
        run(console, 0, 90);
        int dark = 0;
        for (int y = 0; y < PocketKhlop.HEIGHT; y++) {
            for (int x = 0; x < PocketKhlop.WIDTH; x++) {
                dark += console.shade(x, y) == 3 ? 1 : 0;
            }
        }
        assertTrue(dark > 100, "its name");
        run(console, 0, 40);
        assertTrue(text(console).contains("> 1 PLAYER"));
        run(console, PocketKhlop.A, 3);
        run(console, 0, 600);
        assertTrue(text(console).contains("GAME OVER"), "it runs into the wall");
        float loudest = 0;
        for (float sample : console.takeSound()) {
            loudest = Math.max(loudest, Math.abs(sample));
        }
        assertTrue(loudest <= 1);
    }

    @Test
    void twoPlayWithACable() throws IOException {
        PocketKhlop[] two = connected("snake", 1);
        String a = text(two[0]), b = text(two[1]);
        assertTrue(a.contains("FIRST 0") && b.contains("SECOND 0"), a + b);
        assertNotEquals(a.contains("0< "), b.contains("0< "), "each knows which one it is");
        // Only one of them turns, and both see it
        run(two[0], PocketKhlop.DOWN, two[1], 0, 3);
        run(two[0], 0, two[1], 0, 200);
        assertEquals(text(two[0]).lines().skip(1).toList(), text(two[1]).lines().skip(1).toList());
        run(two[0], 0, two[1], 0, 300);
        assertTrue(text(two[0]).contains("WINS") || text(two[0]).contains("DRAW"), text(two[0]));
    }

    @Test
    void cablePulledOut() throws IOException {
        PocketKhlop[] two = connected("tennis", 2);
        assertTrue(text(two[0]).contains("YOU") && text(two[1]).contains("YOU"));
        run(two[0], 0, 200);
        run(two[1], 0, 200);
        assertTrue(text(two[0]).contains("is gone") && text(two[1]).contains("is gone"), text(two[0]) + text(two[1]));
    }

    /** That is how the players' computers stay together: each begins with the same states and gets the same buttons. */
    @Test
    void twoComputersAgree() throws IOException {
        PocketKhlop[] here = connected("snake", 1);
        PocketRom rom = PocketRom.of(file("snake"));
        PocketKhlop first = PocketKhlop.load(rom, here[0].save()), second = PocketKhlop.load(rom, here[1].save());
        for (int i = 0; i < 400; i++) {
            int a = i % 90 < 5 ? PocketKhlop.UP : 0, b = i % 70 < 5 ? PocketKhlop.LEFT : 0;
            PocketKhlop.frame(here[0], a, here[1], b);
            PocketKhlop.frame(first, a, second, b);
        }
        assertEquals(here[0].checksum(), first.checksum());
        assertEquals(here[1].checksum(), second.checksum());
    }

    @Test
    void minesKeepRecords() throws IOException {
        PocketKhlop console = console("mines", 3);
        run(console, 0, 130);
        run(console, PocketKhlop.A, 3);
        run(console, 0, 10);
        run(console, PocketKhlop.A, 3);
        run(console, 0, 100);
        assertTrue(text(console).contains("TIME 001"), text(console));
        byte[] memory = console.battery();
        assertEquals('M', memory[0]);
        PocketKhlop next = console("mines", 3);
        next.insertBattery(memory);
        assertEquals('I', next.look(0xA001));
    }

    @Test
    void refusesWhatIsNotACartridge() throws IOException {
        byte[] file = file("snake");
        assertTrue(PocketRom.looksLikeOne(file));
        byte[] damaged = file.clone();
        damaged[0x140] ^= 1;
        assertEquals("format", assertThrows(IllegalArgumentException.class, () -> PocketRom.of(damaged)).getMessage());
        byte[] colour = file.clone();
        colour[0x143] = (byte) 0xC0;
        colour[0x14D] -= (byte) 0x40;
        assertTrue(PocketRom.of(colour).onlyColours() && !PocketRom.of(file).onlyColours());
    }

    @Test
    void damagedStatesDoNoHarm() throws IOException {
        damage(console("tennis", 0));
        damage(new PocketKhlop(PocketRom.of(file("tennis")), 0, true));
    }

    private static void damage(PocketKhlop console) throws IOException {
        run(console, 0, 200);
        byte[] state = console.save();
        PocketRom rom = PocketRom.of(file("tennis"));
        assertNotNull(PocketKhlop.load(rom, state));
        assertNull(PocketKhlop.load(PocketRom.of(file("snake")), state));
        assertNull(PocketKhlop.load(rom, java.util.Arrays.copyOf(state, state.length - 1)));
        var random = new java.util.Random(5);
        int loaded = 0;
        for (int i = 0; i < 100; i++) {
            byte[] damaged = state.clone();
            for (int k = 0; k < 4; k++) {
                damaged[12 + random.nextInt(damaged.length - 12)] = (byte) random.nextInt();
            }
            PocketKhlop odd = PocketKhlop.load(rom, damaged);
            if (odd != null) {
                loaded++;
                run(odd, 0, 3);
            }
        }
        assertFalse(loaded == 0);
    }
}
