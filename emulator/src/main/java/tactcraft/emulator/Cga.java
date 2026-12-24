package tactcraft.emulator;

/** CGA registers. The picture itself lives in memory at B8000; the client draws it. */
public final class Cga {
    static final int MEMORY = 0xB8000;
    static final int MEMORY_SIZE = 0x4000;
    private static final int CLOCKS_PER_LINE = 76;
    private static final int LINES = 262;

    private final int[] crtc = new int[18];
    private int crtcIndex;
    private int mode;
    private int palette;

    int read(int port, long now) {
        return switch (port) {
            case 0x3D5 -> crtcIndex >= 12 && crtcIndex < 18 ? crtc[crtcIndex] : 0xFF;
            case 0x3DA -> status(now);
            default -> 0xFF;
        };
    }

    private static int status(long now) {
        int position = (int) (now % (CLOCKS_PER_LINE * LINES));
        int line = position / CLOCKS_PER_LINE;
        boolean blank = line >= 200 || position % CLOCKS_PER_LINE >= 53;
        boolean retrace = line >= 224 && line < 240;
        return 0xF0 | (blank ? 1 : 0) | (retrace ? 8 : 0);
    }

    void write(int port, int value) {
        switch (port) {
            case 0x3D4 -> crtcIndex = value & 31;
            case 0x3D5 -> {
                if (crtcIndex < crtc.length) {
                    crtc[crtcIndex] = value;
                }
            }
            case 0x3D8 -> mode = value;
            case 0x3D9 -> palette = value;
            default -> { }
        }
    }

    public boolean isEnabled() { return (mode & 8) != 0; }

    public boolean isGraphics() { return (mode & 2) != 0; }

    public int columns() { return (mode & 1) != 0 ? 80 : 40; }

    public int rows() { return 25; }

    /** Mode control register (3D8) and colour select register (3D9), for the renderer. */
    public int modeRegister() { return mode; }

    public int paletteRegister() { return palette; }

    /** First displayed cell, counted in characters from the start of video memory. */
    public int startCell() { return (crtc[12] << 8 | crtc[13]) & 0x1FFF; }

    /** Cell under the cursor, in the same units, or -1 when the cursor is hidden. */
    public int cursorCell() {
        return (crtc[10] & 0x20) != 0 ? -1 : (crtc[14] << 8 | crtc[15]) & 0x1FFF;
    }
}
