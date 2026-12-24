package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;

class ScreenTest {
    @Test
    void deltasRestoreEveryChange() {
        Random random = new Random(1);
        byte[] before = new byte[0];
        for (int round = 0; round < 500; round++) {
            byte[] after = Arrays.copyOf(before, random.nextBoolean() ? 4000 : 16384);
            for (int change = random.nextInt(40); change > 0; change--) {
                int start = random.nextInt(after.length);
                int end = Math.min(after.length, start + random.nextInt(200));
                Arrays.fill(after, start, end, (byte) random.nextInt(4));
            }
            assertArrayEquals(after, ScreenDelta.apply(before, ScreenDelta.encode(before, after), after.length));
            before = after;
        }
    }

    @Test
    void anUnchangedScreenCostsNothing() {
        byte[] data = {1, 2, 3};
        assertEquals(0, ScreenDelta.encode(data, data).length);
    }

    @Test
    void malformedDeltasAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> ScreenDelta.apply(new byte[10], new byte[] {8, 5, 0, 0}, 10));
        assertThrows(IllegalArgumentException.class, () -> ScreenDelta.apply(new byte[10], new byte[] {(byte) 0x80}, 10));
    }

    @Test
    void drawsTextCursorAndGraphics() {
        int[] pixels = new int[ScreenRenderer.MAX_PIXELS];

        byte[] text = new byte[4000];
        text[162] = (byte) 0xDD;
        text[163] = 0x1E;  // left half block, yellow on blue, in row 1, column 1
        ScreenRenderer.render(new ScreenFrame(VideoCard.CGA, 0x29, 0, 80, 0, text), true, pixels);
        assertEquals(0xFFFFFF55, pixels[8 * 640 + 8]);
        assertEquals(0xFF0000AA, pixels[8 * 640 + 12]);

        text[163] = 0x0A;
        text[162] = (byte) 0xC4;  // a horizontal line must reach the ninth column on MDA
        ScreenRenderer.render(new ScreenFrame(VideoCard.MDA, 0x29, 0, 80, 0, text), true, pixels);
        int lit = 0;
        for (int y = 14; y < 28; y++) {
            for (int x = 9; x < 18; x++) {
                lit += pixels[y * 720 + x] != 0xFF000000 ? 1 : 0;
            }
        }
        assertEquals(9, lit);
        assertEquals(0xFF000000, pixels[11 * 720], "cursor in the last row of the first cell");

        byte[] graphics = new byte[16384];
        graphics[0x2000] = 0x40;  // row 1, first pixel, colour 1
        ScreenRenderer.render(new ScreenFrame(VideoCard.CGA, 0x0A, 0x30, 40, -1, graphics), true, pixels);
        assertEquals(0xFF55FFFF, pixels[640]);
        assertEquals(0xFF000000, pixels[642]);
    }
}
