package tactcraft.emulator;

/** IMA ADPCM: recorded sound in half the space, four bits a sample. Every packet can be read by itself. */
public final class Adpcm {
    private static final int[] INDEX = {-1, -1, -1, -1, 2, 4, 6, 8};
    private static final int[] STEPS = new int[89];

    static {
        double step = 7;
        for (int i = 0; i < STEPS.length; i++, step *= 1.1) {
            STEPS[i] = (int) step;
        }
    }

    /** What the coder remembers between two samples. */
    private int value, index;

    /** @param samples unsigned, 80h is silence */
    public static byte[] pack(byte[] samples) {
        Adpcm coder = new Adpcm();
        coder.value = samples.length == 0 ? 0 : level(samples[0]);
        // Begin with a step that suits the sound, or it would take a while to follow.
        int change = 0;
        for (int i = 1; i < Math.min(samples.length, 32); i++) {
            change = Math.max(change, Math.abs(level(samples[i]) - level(samples[i - 1])));
        }
        while (coder.index < STEPS.length - 1 && STEPS[coder.index] < change / 2) {
            coder.index++;
        }
        byte[] packed = new byte[2 + (samples.length + 1) / 2];
        packed[0] = samples.length == 0 ? (byte) 0x80 : samples[0];
        packed[1] = (byte) coder.index;
        for (int i = 0; i < samples.length; i++) {
            packed[2 + i / 2] |= (byte) (coder.encode(level(samples[i])) << 4 * (i & 1));
        }
        return packed;
    }

    /** @param count of samples, 16 bits each */
    public static short[] unpack(byte[] packed, int count) {
        if (packed.length < 2) {
            return new short[0];
        }
        Adpcm coder = new Adpcm();
        coder.value = level(packed[0]);
        coder.index = Math.clamp(packed[1], 0, STEPS.length - 1);
        short[] samples = new short[Math.min(count, (packed.length - 2) * 2)];
        for (int i = 0; i < samples.length; i++) {
            coder.decode(packed[2 + i / 2] >> 4 * (i & 1) & 15);
            samples[i] = (short) coder.value;
        }
        return samples;
    }

    private static int level(byte sample) { return (sample & 0xFF) - 0x80 << 8; }

    private int encode(int wanted) {
        int difference = wanted - value, step = STEPS[index];
        int code = Math.min(7, Math.abs(difference) * 4 / step) | (difference < 0 ? 8 : 0);
        decode(code);
        return code;
    }

    private void decode(int code) {
        int step = STEPS[index], change = (2 * (code & 7) + 1) * step / 8;
        value = Math.clamp(value + ((code & 8) != 0 ? -change : change), Short.MIN_VALUE, Short.MAX_VALUE);
        index = Math.clamp(index + INDEX[code & 7], 0, STEPS.length - 1);
    }
}
