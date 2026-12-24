package tactcraft.emulator;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.Arrays;

/**
 * The 1 MiB physical address space of an 8086. Addresses wrap at 20 bits.
 * Anything that is not mapped as RAM ignores writes; unmapped space reads as 0xFF.
 */
public final class Memory {
    public static final int SIZE = 1 << 20;
    private static final int MASK = SIZE - 1;
    private static final int PAGE_SHIFT = 12;
    private static final int PAGE_SIZE = 1 << PAGE_SHIFT;

    private final byte[] data = new byte[SIZE];
    private final boolean[] writable = new boolean[SIZE >> PAGE_SHIFT];

    public Memory() {
        Arrays.fill(data, (byte) 0xFF);
    }

    /** Maps zeroed RAM. Start and length must be multiples of 4 KiB. */
    public void mapRam(int start, int length) {
        if (((start | length) & (PAGE_SIZE - 1)) != 0) {
            throw new IllegalArgumentException("RAM must be aligned to 4 KiB");
        }
        Arrays.fill(data, start, start + length, (byte) 0);
        Arrays.fill(writable, start >> PAGE_SHIFT, (start + length) >> PAGE_SHIFT, true);
    }

    /** Copies bytes in from the host side, ignoring write protection. Also used to install ROMs. */
    public void load(int start, byte[] bytes) {
        System.arraycopy(bytes, 0, data, start, bytes.length);
    }

    /** Copies bytes out to the host side. */
    public byte[] dump(int start, int length) {
        return Arrays.copyOfRange(data, start, start + length);
    }

    /** First address whose content differs from the given image, or -1. For tests. */
    int mismatch(byte[] image) {
        return Arrays.mismatch(data, image);
    }

    /** Writes the contents of all RAM. ROM comes from the configuration. */
    void save(DataOutput out) throws IOException {
        for (int page = 0; page < writable.length; page++) {
            if (writable[page]) {
                out.write(data, page << PAGE_SHIFT, PAGE_SIZE);
            }
        }
    }

    void load(DataInput in) throws IOException {
        for (int page = 0; page < writable.length; page++) {
            if (writable[page]) {
                in.readFully(data, page << PAGE_SHIFT, PAGE_SIZE);
            }
        }
    }

    public int read8(int address) {
        return data[address & MASK] & 0xFF;
    }

    public void write8(int address, int value) {
        address &= MASK;
        if (writable[address >> PAGE_SHIFT]) {
            data[address] = (byte) value;
        }
    }
}
