package tactcraft.emulator;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.Arrays;

/**
 * An EGA or VGA card with 256 KiB in four planes. The registers decide what the picture is, so it also shows modes that
 * no BIOS knows, such as those that games make up.
 */
final class VgaAdapter implements DisplayAdapter, Memory.Window {
    private static final int SIZE = 0x10000;
    private static final long FRAME_TIME = Pit8253.FREQUENCY / 70;
    private static final int[] EXPAND = new int[16];

    static {
        for (int i = 0; i < 16; i++) {
            EXPAND[i] = (i & 1) * 0xFF | (i >> 1 & 1) * 0xFF00 | (i >> 2 & 1) * 0xFF0000 | (i >> 3 & 1) * 0xFF000000;
        }
    }

    private final boolean vga;
    /** A byte of each plane at every address, plane 0 lowest. */
    private final int[] memory = new int[SIZE];
    private int latch;

    private final int[] crtc = new int[25], sequencer = new int[5], graphics = new int[9], attribute = new int[21];
    private int crtcIndex, sequencerIndex, graphicsIndex, attributeIndex, misc, feature;
    private boolean attributeData;
    private final byte[] colours = new byte[768];
    private int colourMask = 0xFF, colourRead, colourWrite, colourPart;
    private boolean colourReading;

    private boolean dirty = true, fontDirty = true, customFont;
    private ScreenFrame last;

    VgaAdapter(boolean vga) { this.vga = vga; }

    private VideoCard card() { return vga ? VideoCard.VGA : VideoCard.EGA; }

    // ---- Memory ----

    /** Where the window begins that the card shows to the processor; -1 when the address is outside of it. */
    private int offset(int address) {
        return switch (graphics[6] >> 2 & 3) {
            case 0 -> address - 0xA0000;
            case 1 -> address < 0xB0000 ? address - 0xA0000 : -1;
            case 2 -> address >= 0xB0000 && address < 0xB8000 ? address - 0xB0000 : -1;
            default -> address >= 0xB8000 ? address - 0xB8000 : -1;
        };
    }

    private boolean isChained() { return (sequencer[4] & 8) != 0; }

    private boolean isOddEven() { return (sequencer[4] & 4) == 0; }

    @Override
    public int peek(int address) {
        int offset = offset(address);
        if (offset < 0 || (misc & 2) == 0) {
            return 0xFF;
        }
        int plane = graphics[4] & 3;
        if (isChained()) {
            plane = offset & 3;
            offset &= ~3;
        } else if (isOddEven()) {
            plane = plane & 2 | offset & 1;
            offset &= ~1;
        }
        latch = memory[offset & SIZE - 1];
        if ((graphics[5] & 8) == 0) {
            return latch >>> plane * 8 & 0xFF;
        }
        int different = (latch ^ EXPAND[graphics[2] & 15]) & EXPAND[graphics[7] & 15];
        return ~(different | different >>> 8 | different >>> 16 | different >>> 24) & 0xFF;
    }

    @Override
    public void poke(int address, int value) {
        int offset = offset(address);
        if (offset < 0 || (misc & 2) == 0) {
            return;
        }
        int planes = sequencer[2] & 15;
        if (isChained()) {
            planes &= 1 << (offset & 3);
            offset &= ~3;
        } else if (isOddEven()) {
            planes &= (offset & 1) == 0 ? 5 : 10;
            offset &= ~1;
        }
        offset &= SIZE - 1;
        int mode = graphics[5] & 3, bits = graphics[8] * 0x01010101, data;
        if (mode == 1) {
            data = latch;
        } else {
            if (mode == 2) {
                data = EXPAND[value & 15];
            } else {
                int turn = graphics[3] & 7;
                int turned = (value >> turn | value << 8 - turn) & 0xFF;
                if (mode == 3) {
                    bits &= turned * 0x01010101;
                    data = EXPAND[graphics[0] & 15];
                } else {
                    int fixed = EXPAND[graphics[1] & 15];
                    data = turned * 0x01010101 & ~fixed | EXPAND[graphics[0] & 15] & fixed;
                }
            }
            data = switch (graphics[3] >> 3 & 3) {
                case 0 -> data;
                case 1 -> data & latch;
                case 2 -> data | latch;
                default -> data ^ latch;
            };
            data = data & bits | latch & ~bits;
        }
        int mask = EXPAND[planes], before = memory[offset], after = before & ~mask | data & mask;
        if (after != before) {
            memory[offset] = after;
            dirty = true;
            fontDirty |= (planes & 4) != 0;
        }
    }

    // ---- Registers ----

    @Override
    public int read(int port, long now) {
        int crtcBase = (misc & 1) != 0 ? 0x3D4 : 0x3B4;
        if (port == crtcBase + 6) {
            attributeData = false;
            return status(now);
        }
        if (port == crtcBase) {
            return crtcIndex;
        }
        if (port == crtcBase + 1) {
            return crtcIndex < crtc.length && (vga || crtcIndex >= 12 && crtcIndex < 16) ? crtc[crtcIndex] : 0xFF;
        }
        if (port == 0x3C2) {
            return vga ? 0x10 : 0;
        }
        if (!vga) {
            return 0xFF;
        }
        return switch (port) {
            case 0x3C0 -> attributeIndex;
            case 0x3C1 -> (attributeIndex & 31) < attribute.length ? attribute[attributeIndex & 31] : 0xFF;
            case 0x3C4 -> sequencerIndex;
            case 0x3C5 -> sequencerIndex < sequencer.length ? sequencer[sequencerIndex] : 0xFF;
            case 0x3C6 -> colourMask;
            case 0x3C7 -> colourReading ? 3 : 0;
            case 0x3C8 -> colourWrite;
            case 0x3C9 -> {
                int value = colours[colourRead * 3 + colourPart];
                if (++colourPart == 3) {
                    colourPart = 0;
                    colourRead = colourRead + 1 & 0xFF;
                }
                yield value;
            }
            case 0x3CA -> feature;
            case 0x3CC -> misc;
            case 0x3CE -> graphicsIndex;
            case 0x3CF -> graphicsIndex < graphics.length ? graphics[graphicsIndex] : 0xFF;
            default -> 0xFF;
        };
    }

    /** 70 pictures a second of 449 lines, of which 400 are visible. */
    private static int status(long now) {
        long position = now % FRAME_TIME * 449, line = position / FRAME_TIME;
        boolean blank = line >= 400 || position % FRAME_TIME > FRAME_TIME * 4 / 5;
        return (blank ? 1 : 0) | (line >= 412 && line < 414 ? 8 : 0);
    }

    @Override
    public void write(int port, int value) {
        int crtcBase = (misc & 1) != 0 ? 0x3D4 : 0x3B4;
        dirty = true;
        if (port == crtcBase) {
            crtcIndex = value & 31;
        } else if (port == crtcBase + 1) {
            if (crtcIndex == 7 && isProtected()) {
                crtc[7] = crtc[7] & ~0x10 | value & 0x10;
            } else if (crtcIndex < crtc.length && (crtcIndex > 7 || !isProtected())) {
                crtc[crtcIndex] = value;
            }
        } else if (port == crtcBase + 6) {
            feature = value;
        } else {
            switch (port) {
                case 0x3C0 -> {
                    if (!attributeData) {
                        attributeIndex = value & 0x3F;
                    } else if ((attributeIndex & 31) < attribute.length
                            && ((attributeIndex & 31) > 15 || (attributeIndex & 0x20) == 0)) {
                        attribute[attributeIndex & 31] = value & ((attributeIndex & 31) < 16 ? 0x3F : 0xFF);
                    }
                    attributeData = !attributeData;
                }
                case 0x3C2 -> misc = value;
                case 0x3C4 -> sequencerIndex = value & 7;
                case 0x3C5 -> {
                    if (sequencerIndex < sequencer.length) {
                        sequencer[sequencerIndex] = value;
                        fontDirty = true;
                    }
                }
                case 0x3C6 -> colourMask = value;
                case 0x3C7 -> {
                    colourRead = value;
                    colourPart = 0;
                    colourReading = true;
                }
                case 0x3C8 -> {
                    colourWrite = value;
                    colourPart = 0;
                    colourReading = false;
                }
                case 0x3C9 -> {
                    colours[colourWrite * 3 + colourPart] = (byte) (value & 0x3F);
                    if (++colourPart == 3) {
                        colourPart = 0;
                        colourWrite = colourWrite + 1 & 0xFF;
                    }
                }
                case 0x3CE -> graphicsIndex = value & 15;
                case 0x3CF -> {
                    if (graphicsIndex < graphics.length) {
                        graphics[graphicsIndex] = value;
                    }
                }
                default -> { }
            }
        }
    }

    private boolean isProtected() { return vga && (crtc[17] & 0x80) != 0; }

    // ---- The picture ----

    @Override
    public ScreenFrame frame(Memory mem) {
        if (dirty || last == null) {
            dirty = false;
            last = draw();
        }
        return last;
    }

    private ScreenFrame draw() {
        int characters = crtc[1] + 1;
        int height = (crtc[18] | (crtc[7] & 2) << 7 | (vga ? (crtc[7] & 0x40) << 3 : 0)) + 1;
        if ((attributeIndex & 0x20) == 0 || (sequencer[1] & 0x20) != 0 || characters < 20 || characters > 100 || height < 100) {
            return ScreenFrame.blank(card());
        }
        height = Math.min(height, ScreenFrame.MAX_HEIGHT);
        return (attribute[16] & 1) != 0 ? drawGraphics(characters, height) : drawText(characters, height);
    }

    private int start() { return crtc[12] << 8 | crtc[13]; }

    /** From the counter of the picture to an address in the planes. */
    private int address(int counter) {
        if ((crtc[20] & 0x40) != 0) {
            return counter << 2 & SIZE - 1;
        }
        if ((crtc[23] & 0x40) != 0) {
            return counter & SIZE - 1;
        }
        return counter << 1 & SIZE - 1;
    }

    private ScreenFrame drawText(int columns, int height) {
        int cellHeight = (crtc[9] & 31) + 1, rows = Math.clamp(height / cellHeight, 1, 60), start = start();
        if (fontDirty) {
            fontDirty = false;
            customFont = !isUsualFont(cellHeight);
        }
        boolean font = customFont && cellHeight > 1;
        byte[] data = new byte[2 + 48 + columns * rows * 2 + (font ? 256 * cellHeight : 0)];
        boolean nine = vga && (sequencer[1] & 1) == 0;
        data[0] = (byte) ((font ? ScreenFrame.OWN_FONT : 0) | (nine ? ScreenFrame.NINE_DOTS : 0)
                | ((attribute[16] & 4) != 0 ? ScreenFrame.JOINED : 0));
        data[1] = (byte) rows;
        palette(data, 2, height);
        int at = 50;
        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                int cell = memory[address(start + row * crtc[19] * 2 + column)];
                data[at++] = (byte) cell;
                data[at++] = (byte) (cell >> 8);
            }
        }
        if (font) {
            int from = fontAddress();
            for (int c = 0; c < 256; c++) {
                for (int y = 0; y < cellHeight; y++) {
                    data[at++] = (byte) (memory[from + c * 32 + y & SIZE - 1] >> 16);
                }
            }
        }
        int cursor = -1, position = (crtc[14] << 8 | crtc[15]) - start & 0xFFFF, stride = crtc[19] * 2;
        if ((crtc[10] & 0x20) == 0 && stride > 0 && position / stride < rows && position % stride < columns) {
            cursor = position / stride * columns + position % stride;
        }
        int shape = cellHeight | (crtc[10] & 31) << 8 | (crtc[11] & 31) << 16;
        return new ScreenFrame(card(), (attribute[16] & 8) != 0 ? 0x20 : 0, shape, columns, cursor, data);
    }

    private int fontAddress() {
        int select = sequencer[3] >> 1 & 6 | sequencer[3] >> 4 & 1;  // font A, for characters without the other bit
        return (select >> 1) * 0x4000 + (select & 1) * 0x2000;
    }

    private boolean isUsualFont(int cellHeight) {
        byte[] usual = ScreenRenderer.usualFont(cellHeight);
        if (usual == null) {
            return false;
        }
        int from = fontAddress();
        for (int c = 0; c < 256; c++) {
            for (int y = 0; y < cellHeight; y++) {
                if (usual[c * cellHeight + y] != (byte) (memory[from + c * 32 + y & SIZE - 1] >> 16)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The colours of the 16 numbers that the planes can make, six bits for each part. */
    private void palette(byte[] target, int at, int height) {
        for (int i = 0; i < 16; i++) {
            int c = attribute[i];
            if (vga) {
                c = (attribute[16] & 0x80) != 0 ? c & 15 | (attribute[20] & 15) << 4 : c & 63 | (attribute[20] & 12) << 4;
                System.arraycopy(colours, (c & colourMask) * 3, target, at + i * 3, 3);
                continue;
            }
            for (int part = 0; part < 3; part++) {
                int strong = c >> 2 - part & 1, weak = height <= 200 ? c >> 4 & 1 : c >> 5 - part & 1;
                target[at + i * 3 + part] = (byte) (strong * 42 + weak * 21);
            }
            if (height <= 200 && (c & 0x17) == 6) {
                target[at + i * 3 + 1] = 21;  // the monitor turns dark yellow into brown
            }
        }
    }

    private ScreenFrame drawGraphics(int characters, int height) {
        boolean many = vga && (graphics[5] & 0x40) != 0, pairs = (graphics[5] & 0x20) != 0;
        int repeats = vga && (crtc[9] & 0x80) != 0 ? 2 : 1, scans = (crtc[9] & 31) + 1;
        boolean lineIsAddress = (crtc[23] & 1) == 0;  // as a CGA keeps odd lines apart
        int linesPerRow = lineIsAddress ? repeats : repeats * scans;
        int width = characters * (many ? 4 : 8), rows = height / linesPerRow;
        int split = (crtc[24] | (crtc[7] & 0x10) << 4 | (vga ? (crtc[9] & 0x40) << 3 : 0)) + 1;
        int splitRow = split >= height ? rows : split / linesPerRow;
        int header = many ? 768 : 48, shown = attribute[18] & 15;
        byte[] data = new byte[header + (many ? width * rows : width * rows / 2)];
        if (many) {
            for (int i = 0; i < 256; i++) {
                System.arraycopy(colours, (i & colourMask) * 3, data, i * 3, 3);
            }
        } else {
            palette(data, 0, height);
        }
        int at = header, pan = Math.min(attribute[19] & 15, 7);
        byte[] line = new byte[(characters + 1) * 8];
        for (int y = 0; y < rows; y++) {
            boolean below = y >= splitRow;
            int row = below ? y - splitRow : y;
            int counter = (below ? 0 : start()) + (lineIsAddress ? row / scans : row) * crtc[19] * 2;
            int bank = lineIsAddress ? (row % scans & 1) << 13 : 0;
            int shift = below && (attribute[16] & 0x20) != 0 ? 0 : pan;
            if (many) {
                int x = -(shift >> 1);
                for (int c = 0; x < width; c++) {
                    int cell = memory[address(counter + c)];
                    for (int i = 0; i < 4; i++, x++, cell >>>= 8) {
                        if (x >= 0 && x < width) {
                            data[at + x] = (byte) cell;
                        }
                    }
                }
                at += width;
                continue;
            }
            int cells = characters + (shift > 0 ? 1 : 0);
            for (int c = 0; c < cells; c++) {
                int address = address(counter + c);
                int cell = memory[lineIsAddress ? address & ~0x2000 | bank : address];
                if (pairs) {
                    int first = cell & 0xFF, second = cell >> 8 & 0xFF, third = cell >> 16 & 0xFF, fourth = cell >>> 24;
                    for (int i = 0; i < 4; i++) {
                        line[c * 8 + i] = (byte) (first >> 6 - i * 2 & 3 | (third >> 6 - i * 2 & 3) << 2);
                        line[c * 8 + 4 + i] = (byte) (second >> 6 - i * 2 & 3 | (fourth >> 6 - i * 2 & 3) << 2);
                    }
                } else if (cell == 0) {
                    Arrays.fill(line, c * 8, c * 8 + 8, (byte) 0);
                } else {
                    for (int i = 0; i < 8; i++) {
                        int bits = cell >>> 7 - i & 0x01010101;
                        line[c * 8 + i] = (byte) (bits | bits >> 7 | bits >> 14 | bits >> 21);
                    }
                }
            }
            for (int x = 0; x < width; x += 2) {
                data[at++] = (byte) ((line[x + shift] & shown) << 4 | line[x + 1 + shift] & shown);
            }
        }
        return new ScreenFrame(card(), 2, many ? 8 : 4, width, -1, data);
    }

    // ---- State ----

    private int[] single() {
        return new int[] {latch, crtcIndex, sequencerIndex, graphicsIndex, attributeIndex, misc, feature, attributeData ? 1 : 0,
                colourMask, colourRead, colourWrite, colourPart, colourReading ? 1 : 0};
    }

    @Override
    public void save(DataOutput out) throws IOException {
        for (int[] registers : new int[][] {single(), crtc, sequencer, graphics, attribute}) {
            for (int value : registers) {
                out.writeInt(value);
            }
        }
        out.write(colours);
        for (int value : memory) {
            out.writeInt(value);
        }
    }

    @Override
    public void load(DataInput in) throws IOException {
        latch = in.readInt();
        crtcIndex = in.readInt() & 31;
        sequencerIndex = in.readInt() & 7;
        graphicsIndex = in.readInt() & 15;
        attributeIndex = in.readInt();
        misc = in.readInt();
        feature = in.readInt();
        attributeData = in.readInt() != 0;
        colourMask = in.readInt() & 0xFF;
        colourRead = in.readInt() & 0xFF;
        colourWrite = in.readInt() & 0xFF;
        colourPart = in.readInt() % 3;
        colourReading = in.readInt() != 0;
        for (int[] registers : new int[][] {crtc, sequencer, graphics, attribute}) {
            for (int i = 0; i < registers.length; i++) {
                registers[i] = in.readInt() & 0xFF;
            }
        }
        in.readFully(colours);
        for (int i = 0; i < SIZE; i++) {
            memory[i] = in.readInt();
        }
        dirty = fontDirty = true;
    }
}
