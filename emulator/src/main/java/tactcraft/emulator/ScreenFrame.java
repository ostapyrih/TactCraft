package tactcraft.emulator;

import java.util.Arrays;

/**
 * An immutable picture as the adapter would send it to the monitor.
 *
 * <p>MDA and CGA send what is in their memory: character and attribute pairs for 25 rows, or 16 KiB of CGA graphics.
 * EGA and VGA put more in front of it. Text: flags, rows, 16 colours, the pairs, and the font unless it is the usual one.
 * Graphics: 16 or 256 colours, then a pixel in each half byte or byte. A colour is three bytes from 0 to 63.
 *
 * @param mode mode control register; bit 1 = graphics, bit 2 = black and white, bit 4 = 640 pixels wide,
 *             bit 5 = attribute bit 7 blinks. EGA and VGA use bits 1 and 5
 * @param palette CGA: colour select register. EGA and VGA: bits of a pixel, or in text modes the height of a character
 *                and in the next bytes the first and last line of the cursor
 * @param columns characters per row in text modes, pixels per row in graphics of EGA and VGA
 * @param cursor cell under the cursor, or -1
 * @param data empty when switched off. Callers must not change it
 */
public record ScreenFrame(VideoCard card, int mode, int palette, int columns, int cursor, byte[] data) {
    public static final int ROWS = 25;
    static final int MAX_HEIGHT = 600;
    static final int OWN_FONT = 1, NINE_DOTS = 2, JOINED = 4;
    private static final int TEXT_HEADER = 50;

    public static ScreenFrame blank(VideoCard card) {
        return new ScreenFrame(card, 0, 0, 80, -1, new byte[0]);
    }

    public boolean isGraphics() { return card != VideoCard.MDA && (mode & 2) != 0; }

    public boolean isBlank() { return data.length == 0; }

    /** Rows of characters in text modes. */
    public int rows() { return card.hasPlanes() && !isBlank() ? data[1] : ROWS; }

    /** Where the character and attribute pairs begin in text modes. */
    public int text() { return card.hasPlanes() ? TEXT_HEADER : 0; }

    /** Pixels per row, as many as the card really produced. */
    public int width() {
        if (card == VideoCard.MDA) {
            return 720;
        }
        if (!card.hasPlanes() || isBlank()) {
            return 640;
        }
        return isGraphics() ? columns : columns * ((data[0] & NINE_DOTS) != 0 ? 9 : 8);
    }

    public int height() {
        if (card == VideoCard.MDA) {
            return 350;
        }
        if (!card.hasPlanes() || isBlank()) {
            return 200;
        }
        if (!isGraphics()) {
            return rows() * (palette & 0xFF);
        }
        return palette == 8 ? (data.length - 768) / columns : (data.length - 48) * 2 / columns;
    }

    /** Whether the numbers fit together. For frames that came over the network. */
    public boolean isValid() {
        if (isBlank()) {
            return true;
        }
        if (columns < 1 || columns > 1000) {
            return false;
        }
        if (!card.hasPlanes()) {
            return data.length >= (isGraphics() ? 0x4000 : columns * ROWS * 2) && (columns == 40 || columns == 80);
        }
        if (isGraphics()) {
            return columns % 8 == 0 && data.length > (palette == 8 ? 768 : 48) && height() >= 1 && height() <= MAX_HEIGHT;
        }
        int cell = palette & 0xFF, pairs = data.length < TEXT_HEADER ? 0 : columns * data[1] * 2;
        return cell >= 1 && cell <= 32 && pairs > 0
                && data.length == TEXT_HEADER + pairs + ((data[0] & OWN_FONT) != 0 ? 256 * cell : 0);
    }

    /** Whether the other frame looks the same. */
    public boolean sameAs(ScreenFrame other) {
        return other != null && card == other.card && mode == other.mode && palette == other.palette
                && columns == other.columns && cursor == other.cursor && Arrays.equals(data, other.data);
    }
}
