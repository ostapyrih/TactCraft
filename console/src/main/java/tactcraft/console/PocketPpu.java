package tactcraft.console;

/** The picture of the pocket console: 160 by 144 dots in four shades of green. A line is drawn when its time of drawing ends. */
final class PocketPpu {
    static final int WIDTH = 160, HEIGHT = 144;
    static final int LINE = 456, LINES = 154;
    private static final int SCAN = 84, DRAW = 168;

    final byte[] video = new byte[0x2000], sprites = new byte[0xA0];
    /** 0 to 3, or 4 while the screen is off, which is a bit lighter still. */
    final byte[] picture = new byte[WIDTH * HEIGHT];
    int control = 0x91, scrollX, scrollY, compare, background = 0xFC, first = 0xFF, second = 0xFF, windowX, windowY;
    private int wanted, dot, line, windowLine, mode;
    private boolean request, skip;
    /** Interrupts, as bits of register FF0F. */
    int interrupts;

    void state(State s) {
        s.of(video);
        s.of(sprites);
        control = s.of(control);
        scrollX = s.of(scrollX);
        scrollY = s.of(scrollY);
        compare = s.of(compare);
        background = s.of(background);
        first = s.of(first);
        second = s.of(second);
        windowX = s.of(windowX);
        windowY = s.of(windowY);
        wanted = s.of(wanted);
        dot = s.of(dot);
        line = s.of(line);
        windowLine = s.of(windowLine);
        mode = s.of(mode);
        request = s.of(request);
        skip = s.of(skip);
        interrupts = s.of(interrupts);
    }

    boolean isSane() {
        return ((control | scrollX | scrollY | compare | background | first | second | windowX | windowY | wanted) >>> 8) == 0 && dot >= 0 && dot < LINE
                && line >= 0 && line < LINES && windowLine >= 0 && windowLine <= LINES && mode >= 0 && mode < 4 && (interrupts & ~3) == 0;
    }

    int line() { return line; }

    int status() { return 0x80 | wanted | (line == compare ? 4 : 0) | (isOn() ? mode : 0); }

    private boolean isOn() { return (control & 0x80) != 0; }

    boolean spritesOpen() { return !isOn() || mode < 2; }

    boolean videoOpen() { return !isOn() || mode != 3; }

    void writeStatus(int value) {
        wanted = value & 0x78;
        check();
    }

    void writeCompare(int value) {
        compare = value;
        check();
    }

    void writeControl(int value) {
        boolean was = isOn();
        control = value;
        if (was && !isOn()) {
            line = dot = windowLine = mode = 0;
            java.util.Arrays.fill(picture, (byte) 4);
        } else if (!was && isOn()) {
            dot = 4;
            skip = true;  // the first picture is not shown
            check();
        }
    }

    /** The interrupt comes when any of the reasons begins, but only if none was there before. */
    private void check() {
        boolean now = isOn() && ((wanted & 0x40) != 0 && line == compare || (wanted & 0x20) != 0 && mode == 2 || (wanted & 0x10) != 0 && mode == 1
                || (wanted & 0x08) != 0 && mode == 0);
        if (now && !request) {
            interrupts |= 2;
        }
        request = now;
    }

    /** Four clocks. */
    void step() {
        if (!isOn()) {
            return;
        }
        dot += 4;
        if (dot >= LINE) {
            dot -= LINE;
            line++;
            if (line == HEIGHT) {
                mode = 1;
                interrupts |= 1;
                if ((wanted & 0x20) != 0 && !request) {
                    interrupts |= 2;
                }
                skip = false;
            } else if (line == LINES) {
                line = windowLine = 0;
            }
            if (line < HEIGHT) {
                mode = 2;
            }
            check();
        } else if (line < HEIGHT) {
            if (mode == 2 && dot >= SCAN) {
                mode = 3;
                check();
            } else if (mode == 3 && dot >= SCAN + DRAW + (scrollX & 7)) {
                if (!skip) {
                    draw();
                }
                mode = 0;
                check();
            }
        }
    }

    private final int[] colours = new int[WIDTH];

    private void draw() {
        java.util.Arrays.fill(colours, 0);
        if ((control & 1) != 0) {
            tiles((control & 8) != 0 ? 0x1C00 : 0x1800, 0, scrollX, scrollY + line & 0xFF);
            if ((control & 0x20) != 0 && line >= windowY && windowX < WIDTH + 7) {
                tiles((control & 0x40) != 0 ? 0x1C00 : 0x1800, windowX - 7, -(windowX - 7), windowLine++);
            }
        }
        int at = line * WIDTH;
        for (int x = 0; x < WIDTH; x++) {
            picture[at + x] = (byte) (background >> colours[x] * 2 & 3);
        }
        if ((control & 2) != 0) {
            sprites(at);
        }
    }

    private void tiles(int map, int from, int shift, int y) {
        int row = map + (y >> 3) * 32;
        for (int x = Math.max(0, from); x < WIDTH; x++) {
            int column = x + shift & 0xFF, tile = video[row + (column >> 3)];
            int address = ((control & 0x10) != 0 ? (tile & 0xFF) * 16 : 0x1000 + tile * 16) + (y & 7) * 2, bit = 7 - (column & 7);
            colours[x] = video[address] >> bit & 1 | (video[address + 1] >> bit & 1) << 1;
        }
    }

    private void sprites(int at) {
        int height = (control & 4) != 0 ? 16 : 8, count = 0;
        int[] found = new int[10];
        for (int i = 0; i < 40 && count < 10; i++) {
            int y = (sprites[i * 4] & 0xFF) - 16;
            if (line >= y && line < y + height) {
                found[count++] = i;
            }
        }
        for (int x = 0; x < WIDTH; x++) {
            int best = 0x1FF, colour = 0, flags = 0;
            for (int k = 0; k < count; k++) {
                int i = found[k] * 4, left = (sprites[i + 1] & 0xFF) - 8;
                if (x < left || x >= left + 8 || left >= best) {
                    continue;
                }
                int attributes = sprites[i + 3] & 0xFF, row = line - (sprites[i] & 0xFF) + 16;
                row = (attributes & 0x40) != 0 ? height - 1 - row : row;
                int tile = sprites[i + 2] & (height == 16 ? 0xFE : 0xFF), bit = (attributes & 0x20) != 0 ? x - left : 7 - x + left;
                int value = video[tile * 16 + row * 2] >> bit & 1 | (video[tile * 16 + row * 2 + 1] >> bit & 1) << 1;
                if (value != 0) {
                    best = left;
                    colour = value;
                    flags = attributes;
                }
            }
            if (colour != 0 && ((flags & 0x80) == 0 || colours[x] == 0)) {
                picture[at + x] = (byte) (((flags & 0x10) != 0 ? second : first) >> colour * 2 & 3);
            }
        }
    }
}
