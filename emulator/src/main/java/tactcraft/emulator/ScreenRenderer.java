package tactcraft.emulator;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Arrays;

/**
 * Turns a frame into ARGB pixels, as many as the card really produced: 640x200 for CGA with its 8x8 characters,
 * 720x350 for MDA with its 9x14 ones, and what the program chose for EGA and VGA.
 */
public final class ScreenRenderer {
    private static final int CGA_WIDTH = 640, CGA_HEIGHT = 200;
    private static final int BLACK = 0xFF000000;

    private static final int[] COLOURS = {
            0xFF000000, 0xFF0000AA, 0xFF00AA00, 0xFF00AAAA, 0xFFAA0000, 0xFFAA00AA, 0xFFAA5500, 0xFFAAAAAA,
            0xFF555555, 0xFF5555FF, 0xFF55FF55, 0xFF55FFFF, 0xFFFF5555, 0xFFFF55FF, 0xFFFFFF55, 0xFFFFFFFF};
    private static final int GREEN = 0xFF26C040, BRIGHT_GREEN = 0xFF7CFF92;

    /** Glyphs of code page 437: a byte per row, leftmost pixel in the top bit. */
    private static final byte[] CGA_FONT = font("font_8x8.bin"), MDA_FONT = font("font_8x14.bin"),
            VGA_FONT = font("font_8x16.bin");

    private ScreenRenderer() { }

    /** Height of the characters that {@link #glyphRow} gives; they are eight pixels wide. */
    public static final int GLYPH_HEIGHT = 14;

    /** A row of a character of code page 437, leftmost pixel in the top bit. */
    public static int glyphRow(int code, int y) { return MDA_FONT[(code & 0xFF) * GLYPH_HEIGHT + y] & 0xFF; }

    /** What the BIOS loads for characters of this height, or null. */
    static byte[] usualFont(int height) { return height == 8 ? CGA_FONT : height == 14 ? MDA_FONT : height == 16 ? VGA_FONT : null; }

    private static byte[] font(String name) {
        try (InputStream in = ScreenRenderer.class.getResourceAsStream(name)) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * @param blink phase of the cursor and of blinking text
     * @param pixels at least width times height of the frame
     */
    public static void render(ScreenFrame frame, boolean blink, int[] pixels) {
        if (frame.isBlank()) {
            Arrays.fill(pixels, BLACK);
        } else if (frame.card().hasPlanes()) {
            int[] colours = colours(frame);
            if (frame.isGraphics()) {
                renderPixels(frame, colours, pixels);
            } else {
                renderPlaneText(frame, colours, blink, pixels);
            }
        } else if (frame.isGraphics()) {
            renderGraphics(frame, pixels);
        } else {
            renderText(frame, blink, pixels);
        }
    }

    private static int[] colours(ScreenFrame frame) {
        byte[] data = frame.data();
        int at = frame.isGraphics() ? 0 : 2;
        int[] colours = new int[frame.isGraphics() && frame.palette() == 8 ? 256 : 16];
        for (int i = 0; i < colours.length; i++) {
            int c = 0xFF;
            for (int part = 0; part < 3; part++) {
                int six = data[at++] & 63;
                c = c << 8 | six << 2 | six >> 4;
            }
            colours[i] = c;
        }
        return colours;
    }

    private static void renderPixels(ScreenFrame frame, int[] colours, int[] pixels) {
        byte[] data = frame.data();
        int count = frame.width() * frame.height();
        if (colours.length == 256) {
            for (int i = 0; i < count; i++) {
                pixels[i] = colours[data[768 + i] & 0xFF];
            }
        } else {
            for (int i = 0; i < count; i += 2) {
                int two = data[48 + (i >> 1)];
                pixels[i] = colours[two >> 4 & 15];
                pixels[i + 1] = colours[two & 15];
            }
        }
    }

    private static void renderPlaneText(ScreenFrame frame, int[] colours, boolean blink, int[] pixels) {
        byte[] data = frame.data();
        int columns = frame.columns(), rows = frame.rows(), height = frame.palette() & 0xFF, width = frame.width();
        int cellWidth = width / columns, text = frame.text(), first = frame.palette() >> 8 & 31, end = frame.palette() >> 16 & 31;
        byte[] font = usualFont(height);
        int fontAt = 0;
        if ((data[0] & ScreenFrame.OWN_FONT) != 0) {
            font = data;
            fontAt = text + columns * rows * 2;
        } else if (font == null) {
            font = CGA_FONT;
        }
        boolean blinking = (frame.mode() & 0x20) != 0, joins = (data[0] & ScreenFrame.JOINED) != 0;
        for (int cell = 0; cell < columns * rows; cell++) {
            int code = data[text + cell * 2] & 0xFF, attribute = data[text + cell * 2 + 1] & 0xFF, back = attribute >> 4;
            boolean hidden = blinking && back >= 8 && !blink, joined = joins && code >= 0xC0 && code <= 0xDF;
            int ink = colours[attribute & 15], paper = colours[blinking ? back & 7 : back];
            int origin = cell / columns * height * width + cell % columns * cellWidth;
            for (int y = 0; y < height; y++) {
                int glyph = fontAt + code * height + y;
                int row = hidden || glyph >= font.length ? 0 : (font[glyph] & 0xFF) << 1;
                if (joined) {
                    row |= row >> 1 & 1;
                }
                if (blink && cell == frame.cursor() && y >= first && y <= end) {
                    row = 0x1FF;
                }
                for (int x = 0; x < cellWidth; x++) {
                    pixels[origin + y * width + x] = (row & 0x100 >> x) != 0 ? ink : paper;
                }
            }
        }
    }

    private static void renderText(ScreenFrame frame, boolean blink, int[] pixels) {
        byte[] data = frame.data();
        boolean mono = frame.card() == VideoCard.MDA;
        byte[] font = mono ? MDA_FONT : CGA_FONT;
        int width = frame.width();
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
