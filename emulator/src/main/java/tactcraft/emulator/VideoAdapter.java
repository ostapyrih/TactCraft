package tactcraft.emulator;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/** An MDA or CGA card: a few registers. The picture itself lives in main memory. */
final class VideoAdapter implements DisplayAdapter {
    private static final int CLOCKS_PER_LINE = 76;
    private static final int LINES = 262;
    private static final int ROWS = 25;

    final VideoCard card;
    private final int[] crtc = new int[18];
    private int crtcIndex;
    private int mode;
    private int palette;

    VideoAdapter(VideoCard card) {
        this.card = card;
    }

    @Override
    public int read(int port, long now) {
        return switch (port - card.ports) {
            case 1 -> crtcIndex >= 12 && crtcIndex < 18 ? crtc[crtcIndex] : 0xFF;
            case 6 -> status(now);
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

    @Override
    public void write(int port, int value) {
        switch (port - card.ports) {
            case 0 -> crtcIndex = value & 31;
            case 1 -> {
                if (crtcIndex < crtc.length) {
                    crtc[crtcIndex] = value;
                }
            }
            case 4 -> mode = value;
            case 5 -> palette = value;
            default -> { }
        }
    }

    @Override
    public ScreenFrame frame(Memory mem) {
        if ((mode & 8) == 0) {
            return ScreenFrame.blank(card);
        }
        if (card == VideoCard.CGA && (mode & 2) != 0) {
            return new ScreenFrame(card, mode, palette, 40, -1, mem.dump(card.memory, card.memorySize));
        }
        int columns = card == VideoCard.MDA || (mode & 1) != 0 ? 80 : 40;
        int cells = card.memorySize / 2;
        int start = (crtc[12] << 8 | crtc[13]) & (cells - 1);
        byte[] text = new byte[columns * ROWS * 2];
        for (int i = 0; i < text.length; i++) {
            text[i] = (byte) mem.read8(card.memory + (start * 2 + i) % card.memorySize);
        }
        int cursor = ((crtc[14] << 8 | crtc[15]) - start) & (cells - 1);
        boolean visible = (crtc[10] & 0x20) == 0 && cursor < columns * ROWS;
        return new ScreenFrame(card, mode, palette, columns, visible ? cursor : -1, text);
    }

    @Override
    public void save(DataOutput out) throws IOException {
        for (int value : crtc) {
            out.writeByte(value);
        }
        out.writeByte(crtcIndex);
        out.writeByte(mode);
        out.writeByte(palette);
    }

    @Override
    public void load(DataInput in) throws IOException {
        for (int i = 0; i < crtc.length; i++) {
            crtc[i] = in.readUnsignedByte();
        }
        crtcIndex = in.readUnsignedByte();
        mode = in.readUnsignedByte();
        palette = in.readUnsignedByte();
    }
}
