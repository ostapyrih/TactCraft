package tactcraft.console;

import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStream;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SimeikoTest {
    static byte[] file(String game) {
        try (InputStream in = Simeiko.class.getResourceAsStream("/tactcraft/cartridge/" + game + ".nes")) {
            return in.readAllBytes();
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    static Simeiko insert(String game) { return new Simeiko(Rom.of(file(game))); }

    static void run(Simeiko console, int frames, int first, int second) {
        for (int i = 0; i < frames; i++) {
            console.frame(first, second);
        }
    }

    /** What is written in a row of the screen. */
    static String row(Simeiko console, int row) {
        StringBuilder text = new StringBuilder();
        for (int x = 0; x < 32; x++) {
            int tile = console.tile(x, row);
            text.append(tile > 32 && tile < 127 ? (char) tile : ' ');
        }
        return text.toString().strip().replaceAll(" +", " ");
    }

    @ParameterizedTest
    @ValueSource(strings = {"snake", "tennis", "bricks"})
    void twoTelevisionsShowTheSame(String game) {
        Rom rom = Rom.of(file(game));
        Simeiko one = new Simeiko(rom), other = new Simeiko(rom);
        Random random = new Random(1);
        int[] a = new int[256 * 240], b = new int[256 * 240];
        for (int second = 0; second < 60; second++) {
            if (second == 20) {
                other = Simeiko.load(rom, one.save());  // somebody comes later
                assertNotNull(other);
            }
            for (int i = 0; i < 6; i++) {
                int first = random.nextInt(256), next = random.nextInt(256);
                run(one, 10, first, next);
                run(other, 10, first, next);
            }
            one.takeSound();
            assertEquals(one.checksum(), other.checksum(), "after " + second + " s");
        }
        one.render(a);
        other.render(b);
        assertArrayEquals(a, b);
    }

    @Test
    void titleAndTheMenu() {
        Simeiko console = insert("snake");
        run(console, 30, 0, 0);
        assertEquals("SNAKE", row(console, 6));
        assertEquals("> 1 PLAYER", row(console, 17));
        run(console, 2, Simeiko.DOWN, 0);
        run(console, 5, 0, 0);
        assertEquals("> 2 PLAYERS", row(console, 19));
    }

    @Test
    void aSnakeAloneHitsTheWall() {
        Simeiko console = insert("snake");
        run(console, 30, 0, 0);
        run(console, 2, Simeiko.START, 0);
        run(console, 400, 0, 0);
        assertEquals("GAME OVER", row(console, 14));
    }

    @Test
    void whoeverHitsTheWallFirstLoses() {
        Simeiko console = insert("snake");
        run(console, 30, 0, 0);
        run(console, 2, Simeiko.SELECT, 0);
        run(console, 2, 0, 0);
        run(console, 2, Simeiko.START, 0);
        run(console, 40, 0, 0);
        run(console, 9, 0, Simeiko.UP);  // the second one turns away and gets to the wall
        run(console, 60, 0, 0);
        run(console, 9, Simeiko.DOWN, 0);
        for (int i = 0; i < 300 && row(console, 14).isEmpty(); i++) {
            console.frame(0, 0);
        }
        assertEquals("GREEN WINS!", row(console, 14));
    }

    @Test
    void theBatteryKeepsTheRecord() {
        Simeiko console = insert("bricks");
        run(console, 30, 0, 0);
        run(console, 2, Simeiko.START, 0);
        for (int i = 0; i < 200 && !row(console, 14).equals("GAME OVER"); i++) {
            run(console, 5, Simeiko.A, 0);
            run(console, 45, 0, 0);
        }
        run(console, 200, 0, 0);
        run(console, 5, Simeiko.START, 0);
        run(console, 30, 0, 0);
        String best = row(console, 23);
        assertTrue(best.matches("BEST \\d{5}") && !best.endsWith("00000"), best);
        Simeiko later = insert("bricks");
        later.insertBattery(console.battery());
        run(later, 30, 0, 0);
        assertEquals(best, row(later, 23));
    }

    @Test
    void gamesHaveSound() {
        Simeiko console = insert("tennis");
        run(console, 60, 0, 0);
        console.takeSound();
        run(console, 60, 0, 0);
        float[] sound = console.takeSound();
        assertTrue(sound.length > 4000 || sound.length == 4096, "" + sound.length);
        float most = 0;
        for (float sample : sound) {
            most = Math.max(most, Math.abs(sample));
        }
        assertTrue(most > 0.05 && most <= 1, "" + most);
    }

    @Test
    void badFilesAreRefused() {
        byte[] good = file("snake");
        assertEquals("format", assertThrows(IllegalArgumentException.class, () -> Rom.of(new byte[100])).getMessage());
        assertEquals("size", assertThrows(IllegalArgumentException.class, () -> Rom.of(java.util.Arrays.copyOf(good, 30000))).getMessage());
        byte[] rare = good.clone();
        rare[6] |= 0x50;
        assertEquals("mapper", assertThrows(IllegalArgumentException.class, () -> Rom.of(rare)).getMessage());
    }

    /** A state comes from another player, who may have changed it. */
    @Test
    void damagedStatesDoNoHarm() {
        Rom rom = Rom.of(file("snake"));
        Simeiko console = new Simeiko(rom);
        run(console, 100, 0, 0);
        byte[] state = console.save();
        assertNull(Simeiko.load(Rom.of(file("tennis")), state));
        assertNull(Simeiko.load(rom, java.util.Arrays.copyOf(state, 500)));
        assertNull(Simeiko.load(rom, new byte[0]));
        Random random = new Random(2);
        int usable = 0;
        for (int i = 0; i < 3000; i++) {
            byte[] changed = state.clone();
            for (int n = 0; n < 1 + i % 4; n++) {
                changed[12 + random.nextInt(i % 2 == 0 ? changed.length - 12 : 200)] = (byte) random.nextInt();
            }
            Simeiko other = Simeiko.load(rom, changed);
            if (other != null) {
                usable++;
                run(other, 3, 255, 255);
            }
        }
        assertTrue(usable > 100, "" + usable);
    }

    @Test
    void anEndlessWaitForThePictureEnds() {
        byte[] stuck = file("snake");
        java.util.Arrays.fill(stuck, 16, 16 + 0x8000, (byte) 0x02);  // the processor stops at once
        run(new Simeiko(Rom.of(stuck)), 100, 0, 0);
    }
}
