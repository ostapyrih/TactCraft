package tactcraft.mod.client;

/**
 * What a television makes of the yellow plug. Brightness and colour share one signal there: colour is a wave whose
 * period is four of the 640 pixels in a line. So thin strokes blur, and dots close together turn into colours, which
 * games of the time used on purpose.
 */
final class Composite {
    /** Degrees of the wave at the first pixel of a line, so that patterns get the colours they had with a real CGA. */
    private static final double PHASE = 187;
    private static final int PERIOD = 4;
    private static final float[] COS = new float[PERIOD], SIN = new float[PERIOD];

    static {
        for (int i = 0; i < PERIOD; i++) {
            COS[i] = (float) Math.cos(Math.toRadians(PHASE - 90 * i));
            SIN[i] = (float) Math.sin(Math.toRadians(PHASE - 90 * i));
        }
    }

    private Composite() { }

    /**
     * Sends a line through the cable and the television.
     *
     * @param colour whether the card sends the burst that tells a set to look for colour
     */
    static void line(int[] pixels, int from, int width, boolean colour) {
        float[] signal = new float[width + PERIOD];  // black after the end
        for (int x = 0; x < width; x++) {
            int argb = pixels[from + x];
            float r = argb >> 16 & 0xFF, g = argb >> 8 & 0xFF, b = argb & 0xFF;
            float y = 0.299F * r + 0.587F * g + 0.114F * b;
            signal[x] = !colour ? y : y + 0.492F * (b - y) * COS[x % PERIOD] + 0.877F * (r - y) * SIN[x % PERIOD];
        }
        for (int x = 0; x < width; x++) {
            float y = 0, u = 0, v = 0;
            for (int i = -1; i < PERIOD - 1; i++) {
                float s = x + i < 0 ? 0 : signal[x + i];
                y += s / PERIOD;
                if (colour) {
                    u += s * COS[(x + i + PERIOD) % PERIOD] * 2 / PERIOD;
                    v += s * SIN[(x + i + PERIOD) % PERIOD] * 2 / PERIOD;
                }
            }
            float b = y + u / 0.492F, r = y + v / 0.877F, g = (y - 0.299F * r - 0.114F * b) / 0.587F;
            pixels[from + x] = 0xFF000000 | clamp(r) << 16 | clamp(g) << 8 | clamp(b);
        }
    }

    private static int clamp(float value) { return Math.clamp(Math.round(value), 0, 255); }
}
