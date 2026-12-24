package tactcraft.telephone;

/** Makes a voice sound like a telephone: only 300 to 3400 Hz get through, and the carbon microphone distorts a little. */
public final class LineFilter {
    private final Section[] sections;

    public LineFilter(double rate) {
        sections = new Section[] {new Section(rate, 300, true), new Section(rate, 300, true),
                new Section(rate, 3400, false), new Section(rate, 3400, false)};
    }

    public void filter(short[] samples) {
        for (int i = 0; i < samples.length; i++) {
            double x = samples[i] / 32768.0;
            for (Section section : sections) {
                x = section.next(x);
            }
            samples[i] = (short) (Math.tanh(1.8 * x) / 1.2 * 32767);
        }
    }

    /** A second-order Butterworth filter. */
    private static final class Section {
        private final double b0, b1, b2, a1, a2;
        private double z1, z2;

        Section(double rate, double hertz, boolean high) {
            double k = Math.tan(Math.PI * hertz / rate), norm = 1 / (1 + Math.sqrt(2) * k + k * k);
            b0 = (high ? 1 : k * k) * norm;
            b1 = (high ? -2 : 2 * k * k) * norm;
            b2 = b0;
            a1 = 2 * (k * k - 1) * norm;
            a2 = (1 - Math.sqrt(2) * k + k * k) * norm;
        }

        double next(double x) {
            double y = b0 * x + z1;
            z1 = b1 * x - a1 * y + z2;
            z2 = b2 * x - a2 * y;
            return y;
        }
    }
}
