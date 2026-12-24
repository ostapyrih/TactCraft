package tactcraft.emulator;

import java.io.ByteArrayOutputStream;

/** Compact difference between two screen contents: repeated (unchanged count, changed count, changed bytes). */
public final class ScreenDelta {
    /** A gap shorter than this costs less to send than to skip. */
    private static final int MIN_GAP = 4;

    private ScreenDelta() { }

    public static byte[] encode(byte[] before, byte[] after) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int position = 0;
        while (true) {
            int start = position;
            while (start < after.length && at(before, start) == after[start]) {
                start++;
            }
            if (start == after.length) {
                return out.toByteArray();
            }
            int end = start + 1;
            for (int same = 0, i = end; i < after.length && same < MIN_GAP; i++) {
                if (at(before, i) == after[i]) {
                    same++;
                } else {
                    same = 0;
                    end = i + 1;
                }
            }
            writeNumber(out, start - position);
            writeNumber(out, end - start);
            out.write(after, start, end - start);
            position = end;
        }
    }

    /**
     * @param size length of the new content
     * @throws IllegalArgumentException if the delta is malformed
     */
    public static byte[] apply(byte[] before, byte[] delta, int size) {
        byte[] after = java.util.Arrays.copyOf(before, size);
        int[] in = {0};
        int position = 0;
        while (in[0] < delta.length) {
            position += readNumber(delta, in);
            int count = readNumber(delta, in);
            if (position + count > size || in[0] + count > delta.length) {
                throw new IllegalArgumentException("malformed screen delta");
            }
            System.arraycopy(delta, in[0], after, position, count);
            in[0] += count;
            position += count;
        }
        return after;
    }

    private static byte at(byte[] data, int index) {
        return index < data.length ? data[index] : 0;
    }

    private static void writeNumber(ByteArrayOutputStream out, int value) {
        out.write(value & 0x7F | (value > 0x7F ? 0x80 : 0));
        if (value > 0x7F) {
            out.write(value >> 7);
        }
    }

    private static int readNumber(byte[] data, int[] in) {
        if (in[0] >= data.length) {
            throw new IllegalArgumentException("malformed screen delta");
        }
        int value = data[in[0]++];
        if (value >= 0) {
            return value;
        }
        if (in[0] >= data.length) {
            throw new IllegalArgumentException("malformed screen delta");
        }
        return value & 0x7F | (data[in[0]++] & 0xFF) << 7;
    }
}
