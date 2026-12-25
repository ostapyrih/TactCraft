package tactcraft.emulator;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * The physical address space: one MiB as on an 8086, and on later machines extended memory above it.
 * Anything that is not mapped as RAM ignores writes; unmapped space reads as 0xFF.
 */
public final class Memory {
    /** A display adapter that wants to see each access to its window, A0000 to BFFFF. */
    interface Window {
        int read(int address);

        void write(int address, int value);
    }

    public static final int SIZE = 1 << 20;
    private static final int PAGE_SHIFT = 12;
    private static final int PAGE_SIZE = 1 << PAGE_SHIFT;
    private static final int CHUNK_SHIFT = 16;
    private static final int CHUNK_SIZE = 1 << CHUNK_SHIFT;
    /** Up to here everything is plain memory, if it is there at all. */
    private static final int CONVENTIONAL = 0xA0000;
    private static final VarHandle SHORT = MethodHandles.byteArrayViewVarHandle(short[].class, ByteOrder.LITTLE_ENDIAN);
    private static final VarHandle INT = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.LITTLE_ENDIAN);

    private final byte[] data = new byte[SIZE];
    private final boolean[] writable = new boolean[SIZE >> PAGE_SHIFT];
    /** Extended memory. A chunk that was never written takes no room. */
    private final byte[][] extended;
    /** Address lines that work. Without A20 the second MiB is the first one again, as programs for the 8086 expect. */
    private int mask = SIZE - 1;
    private Window window;
    private int plainWrites;

    public Memory() { this(0); }

    /** @param extendedKb memory above the first MiB, a multiple of 64 */
    public Memory(int extendedKb) {
        Arrays.fill(data, (byte) 0xFF);
        extended = new byte[extendedKb >> 6][];
    }

    /** Maps zeroed RAM. Start and length must be multiples of 4 KiB. */
    public void mapRam(int start, int length) {
        if (((start | length) & PAGE_SIZE - 1) != 0) {
            throw new IllegalArgumentException("RAM must be aligned to 4 KiB");
        }
        Arrays.fill(data, start, start + length, (byte) 0);
        Arrays.fill(writable, start >> PAGE_SHIFT, start + length >> PAGE_SHIFT, true);
        int page = 0;
        while (page < CONVENTIONAL >> PAGE_SHIFT && writable[page]) {
            page++;
        }
        plainWrites = page << PAGE_SHIFT;
    }

    void setWindow(Window window) { this.window = window; }

    /** For machines with more than 20 address lines. */
    void setA20(boolean on) { mask = on ? -1 : ~SIZE; }

    boolean isA20() { return (mask & SIZE) != 0; }

    /** Copies bytes in from the host side, ignoring write protection. Also used to install ROMs. */
    public void load(int start, byte[] bytes) { System.arraycopy(bytes, 0, data, start, bytes.length); }

    /** Copies bytes out to the host side. */
    public byte[] dump(int start, int length) { return Arrays.copyOfRange(data, start, start + length); }

    /** First address whose content differs from the given image, or -1. For tests. */
    int mismatch(byte[] image) { return Arrays.mismatch(data, image); }

    /** Writes the contents of all RAM. ROM comes from the configuration. */
    void save(DataOutput out) throws IOException {
        for (int page = 0; page < writable.length; page++) {
            if (writable[page]) {
                out.write(data, page << PAGE_SHIFT, PAGE_SIZE);
            }
        }
        for (byte[] chunk : extended) {
            out.writeBoolean(chunk != null);
            if (chunk != null) {
                out.write(chunk);
            }
        }
        out.writeInt(mask);
    }

    void load(DataInput in) throws IOException {
        for (int page = 0; page < writable.length; page++) {
            if (writable[page]) {
                in.readFully(data, page << PAGE_SHIFT, PAGE_SIZE);
            }
        }
        for (int i = 0; i < extended.length; i++) {
            extended[i] = in.readBoolean() ? new byte[CHUNK_SIZE] : null;
            if (extended[i] != null) {
                in.readFully(extended[i]);
            }
        }
        mask = in.readInt();
    }

    public int read8(int address) {
        address &= mask;
        if (address >= 0 && address < CONVENTIONAL) {
            return data[address] & 0xFF;
        }
        return readSpecial(address);
    }

    private int readSpecial(int address) {
        if (address >= 0 && address < SIZE) {
            return window != null && address < 0xC0000 ? window.read(address) : data[address] & 0xFF;
        }
        int chunk = (address >>> CHUNK_SHIFT) - 16;
        if (chunk >= extended.length) {
            return 0xFF;
        }
        byte[] content = extended[chunk];
        return content == null ? 0 : content[address & CHUNK_SIZE - 1] & 0xFF;
    }

    public void write8(int address, int value) {
        address &= mask;
        if (address >= 0 && address < plainWrites) {
            data[address] = (byte) value;
        } else {
            writeSpecial(address, value);
        }
    }

    private void writeSpecial(int address, int value) {
        if (address >= 0 && address < SIZE) {
            if (window != null && address >= CONVENTIONAL && address < 0xC0000) {
                window.write(address, value & 0xFF);
            } else if (writable[address >> PAGE_SHIFT]) {
                data[address] = (byte) value;
            }
            return;
        }
        byte[] content = chunk(address);
        if (content != null) {
            content[address & CHUNK_SIZE - 1] = (byte) value;
        }
    }

    /** The chunk to write to, or null when there is no memory. */
    private byte[] chunk(int address) {
        int chunk = (address >>> CHUNK_SHIFT) - 16;
        if (chunk >= extended.length) {
            return null;
        }
        if (extended[chunk] == null) {
            extended[chunk] = new byte[CHUNK_SIZE];
        }
        return extended[chunk];
    }

    int read16(int address) {
        int a = address & mask;
        if (a >= 0 && a < CONVENTIONAL - 1) {
            return (short) SHORT.get(data, a) & 0xFFFF;
        }
        return read8(address) | read8(address + 1) << 8;
    }

    void write16(int address, int value) {
        int a = address & mask;
        if (a >= 0 && a < plainWrites - 1) {
            SHORT.set(data, a, (short) value);
        } else {
            write8(address, value);
            write8(address + 1, value >> 8);
        }
    }

    int read32(int address) {
        int a = address & mask;
        if (a >= 0 && a < CONVENTIONAL - 3) {
            return (int) INT.get(data, a);
        }
        int offset = a & CHUNK_SIZE - 1, chunk = (a >>> CHUNK_SHIFT) - 16;
        if (chunk >= 0 && chunk < extended.length && offset < CHUNK_SIZE - 3) {
            return extended[chunk] == null ? 0 : (int) INT.get(extended[chunk], offset);
        }
        return read16(address) | read16(address + 2) << 16;
    }

    void write32(int address, int value) {
        int a = address & mask;
        if (a >= 0 && a < plainWrites - 3) {
            INT.set(data, a, value);
            return;
        }
        int offset = a & CHUNK_SIZE - 1, chunk = (a >>> CHUNK_SHIFT) - 16;
        if (chunk >= 0 && chunk < extended.length && offset < CHUNK_SIZE - 3) {
            INT.set(chunk(a), offset, value);
            return;
        }
        write16(address, value);
        write16(address + 2, value >>> 16);
    }
}
