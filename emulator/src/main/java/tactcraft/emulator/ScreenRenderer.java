package tactcraft.emulator;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Arrays;

/**
 * Turns a frame into ARGB pixels, as many as the card really produced: 640x200 for CGA with its 8x8 characters,
 * 720x350 for MDA with its 9x14 ones.
 */
public final class ScreenRenderer {
    public static final int MAX_PIXELS = 720 * 350;
    private static final int CGA_WIDTH = 640, CGA_HEIGHT = 200;
    private static final int BLACK = 0xFF000000;

    private static final int[] COLOURS = {
            0xFF000000, 0xFF0000AA, 0xFF00AA00, 0xFF00AAAA, 0xFFAA0000, 0xFFAA00AA, 0xFFAA5500, 0xFFAAAAAA,
            0xFF555555, 0xFF5555FF, 0xFF55FF55, 0xFF55FFFF, 0xFFFF5555, 0xFFFF55FF, 0xFFFFFF55, 0xFFFFFFFF};
    private static final int GREEN = 0xFF26C040, BRIGHT_GREEN = 0xFF7CFF92;

    /** Glyphs of code page 437: a byte per row, leftmost pixel in the top bit. */
    private static final byte[] CGA_FONT = font("font_8x8.bin"), MDA_FONT = font("font_8x14.bin");

    private ScreenRenderer() { }

    /** Height of the characters that {@link #glyphRow} gives; they are eight pixels wide. */
    public static final int GLYPH_HEIGHT = 14;

    /** A row of a character of code page 437, leftmost pixel in the top bit. */
    public static int glyphRow(int code, int y) { return MDA_FONT[(code & 0xFF) * GLYPH_HEIGHT + y] & 0xFF; }

    public static int width(VideoCard card) { return card == VideoCard.MDA ? 720 : CGA_WIDTH; }

    public static int height(VideoCard card) { return card == VideoCard.MDA ? 350 : CGA_HEIGHT; }

    private static byte[] font(String name) {
        try (InputStream in = ScreenRenderer.class.getResourceAsStream(name)) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** @param blink phase of the cursor and of blinking text */
    public static void render(ScreenFrame frame, boolean blink, int[] pixels) {
        if (frame.isBlank()) {
            Arrays.fill(pixels, BLACK);
        } else if (frame.isGraphics()) {
            renderGraphics(frame, pixels);
        } else {
            renderText(frame, blink, pixels);
        }
    }

    private static void renderText(ScreenFrame frame, boolean blink, int[] pixels) {
        byte[] data = frame.data();
        boolean mono = frame.card() == VideoCard.MDA;
        byte[] font = mono ? MDA_FONT : CGA_FONT;
        int width = width(frame.card());
        int cellWidth = width / frame.columns();
        int cellHeight = font.length / 256;
        int scale = 80 / frame.columns();
        boolean blinking = (frame.mode() & 0x20) != 0;
        for (int cell = 0; cell < frame.columns() * ScreenFrame.ROWS; cell++) {
            int attribute = data[cell * 2 + 1] & 0xFF;
            int code = data[cell * 2] & 0xFF;
            boolean hidden = false;
            boolean underline = false;
            int background = attribute >> 4;
            if (blinking) {
                if (background >= 8 && !blink) {
                    hidden = true;
                }
                background &= 7;
            }
            int front;
            int back;
            if (mono) {
                boolean inverse = (attribute & 0x77) == 0x70;
                int ink = (attribute & 8) != 0 ? BRIGHT_GREEN : GREEN;
                front = inverse ? BLACK : ink;
                back = inverse ? GREEN : BLACK;
                if ((attribute & 0x77) == 0) {
                    front = BLACK;
                } else if ((attribute & 7) == 1) {
                    underline = true;
                }
            } else {
                front = COLOURS[attribute & 15];
                back = COLOURS[background];
            }
            boolean cursor = cell == frame.cursor() && blink;
            // The ninth column repeats the eighth for the line-drawing characters, so that they join up.
            boolean joined = code >= 0xC0 && code <= 0xDF;
            int origin = cell / frame.columns() * cellHeight * width + cell % frame.columns() * cellWidth;
            for (int y = 0; y < cellHeight; y++) {
                int row = hidden ? 0 : (font[code * cellHeight + y] & 0xFF) << 1;
                if (joined) {
                    row |= row >> 1 & 1;
                }
                if (cursor && y >= cellHeight - 2 || underline && y == cellHeight - 2) {
                    row = 0x1FF;
                }
                for (int x = 0; x < cellWidth; x++) {
                    pixels[origin + y * width + x] = (row & 0x100 >> x / scale) != 0 ? front : back;
                }
            }
        }
    }

    private static void renderGraphics(ScreenFrame frame, int[] pixels) {
        byte[] data = frame.data();
        boolean fine = (frame.mode() & 0x10) != 0;
        int[] colours = new int[4];
        colours[0] = COLOURS[frame.palette() & 15];
        int bright = (frame.palette() & 0x10) != 0 ? 8 : 0;
        boolean cyan = (frame.palette() & 0x20) != 0;
        colours[1] = COLOURS[(cyan ? 3 : 2) + bright];
        colours[2] = COLOURS[4 + bright];
        colours[3] = COLOURS[(cyan ? 7 : 6) + bright];
        if (cyan && (frame.mode() & 4) == 0) {
            colours[2] = COLOURS[5 + bright];
        }
        int ink = COLOURS[frame.palette() & 15];
        for (int y = 0; y < CGA_HEIGHT; y++) {
            int line = (y & 1) * 0x2000 + (y >> 1) * 80;
            for (int x = 0; x < CGA_WIDTH; x++) {
                int b = data[line + (x >> 3)];
                pixels[y * CGA_WIDTH + x] = fine
                        ? (b & 0x80 >> (x & 7)) != 0 ? ink : BLACK
                        : colours[b >> (6 - (x & 6)) & 3];
            }
        }
    }
}
