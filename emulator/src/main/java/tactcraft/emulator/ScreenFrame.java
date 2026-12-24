package tactcraft.emulator;

import java.util.Arrays;

/**
 * An immutable picture as the adapter would send it to the monitor.
 *
 * @param mode mode control register; bit 1 = graphics, bit 2 = black and white, bit 4 = 640 pixels wide,
 *             bit 5 = attribute bit 7 blinks
 * @param palette colour select register
 * @param columns characters per row in text modes
 * @param cursor cell under the cursor, or -1
 * @param data character and attribute pairs for 25 rows, or 16 KiB of CGA graphics; empty when switched off.
 *             Callers must not change it
 */
public record ScreenFrame(VideoCard card, int mode, int palette, int columns, int cursor, byte[] data) {
    public static final int ROWS = 25;

    public static ScreenFrame blank(VideoCard card) {
        return new ScreenFrame(card, 0, 0, 80, -1, new byte[0]);
    }

    public boolean isGraphics() { return card == VideoCard.CGA && (mode & 2) != 0; }

    public boolean isBlank() { return data.length == 0; }

    /** Whether the other frame looks the same. */
    public boolean sameAs(ScreenFrame other) {
        return other != null && card == other.card && mode == other.mode && palette == other.palette
                && columns == other.columns && cursor == other.cursor && Arrays.equals(data, other.data);
    }
}
