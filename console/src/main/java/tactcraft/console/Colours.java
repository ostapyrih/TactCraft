package tactcraft.console;

/** The 64 colours. They are computed the way the console makes its signal, so they belong to nobody. */
final class Colours {
    private static final int[][] ALL = new int[8][64];
    /** Voltages: the darker and the brighter half of the wave, for the four rows. */
    private static final double[] LOW = {0.350, 0.518, 0.962, 1.550}, HIGH = {1.094, 1.506, 1.962, 1.962};
    private static final double BLACK = 0.518, WHITE = 1.962;

    static {
        for (int stronger = 0; stronger < 8; stronger++) {
            for (int colour = 0; colour < 64; colour++) {
                ALL[stronger][colour] = compute(colour, stronger);
            }
        }
    }

    static int[] of(int stronger) { return ALL[stronger & 7]; }

    private static int compute(int colour, int stronger) {
        int hue = colour & 15, row = hue > 13 ? 1 : colour >> 4;
        double low = LOW[row], high = HIGH[row];
        if (hue == 0) {
            low = high;
        } else if (hue > 12) {
            high = low;
        }
        double y = 0, i = 0, q = 0;
        for (int phase = 0; phase < 12; phase++) {
            double signal = (hue + phase) % 12 < 6 ? high : low;
            if (hue < 14 && ((stronger & 1) != 0 && phase(0, phase) || (stronger & 2) != 0 && phase(4, phase) || (stronger & 4) != 0 && phase(8, phase))) {
                signal *= 0.746;
            }
            double v = (signal - BLACK) / (WHITE - BLACK) / 12;
            y += v;
            i += v * Math.cos(Math.PI / 6 * (phase + 3.9)) * 1.6;
            q += v * Math.sin(Math.PI / 6 * (phase + 3.9)) * 1.6;
        }
        return 0xFF000000 | channel(y - 1.105 * i + 1.702 * q) << 16 | channel(y - 0.272 * i - 0.647 * q) << 8 | channel(y + 0.956 * i + 0.621 * q);
    }

    private static boolean phase(int colour, int phase) { return (colour + phase) % 12 < 6; }

    private static int channel(double value) { return (int) Math.round(255 * Math.pow(Math.clamp(value, 0, 1), 2.2 / 2.0)); }
}
