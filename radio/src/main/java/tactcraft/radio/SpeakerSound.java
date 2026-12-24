package tactcraft.radio;

import java.util.SplittableRandom;

/** What comes out of the small loudspeaker of a radio: the voice, cut to its band, and the hiss. */
public final class SpeakerSound {
    /** Share of full volume that the hiss of an empty channel has. */
    private static final double HISS = 0.16;
    private static final double TAIL_SECONDS = 0.09, SMOOTH_SECONDS = 0.02;

    private SpeakerSound() { }

    /** How loud the voice is and how loud the hiss, for speech of this quality. FM keeps the voice loud, AM fades. */
    static double voiceLevel(boolean fm, double quality) { return fm ? Math.min(1, quality * 2) : Math.min(1, 0.15 + quality); }

    static double hissLevel(boolean fm, double quality) {
        double rest = 1 - Math.clamp(quality, 0, 1);
        return HISS * (fm ? Math.pow(rest, 1.5) : 0.15 + 0.85 * rest);
    }

    /** The voice of one speaker. */
    public static final class Voice {
        private final double low, high, smooth;
        private final SplittableRandom random = new SplittableRandom();
        private final double rate;
        private double bass, treble1, treble2, gain = 1, target = 1;
        private int hold;

        public Voice(double rate) {
            this.rate = rate;
            low = 1 - Math.exp(-2 * Math.PI * 350 / rate);
            high = 1 - Math.exp(-2 * Math.PI * 2800 / rate);
            smooth = 1 - Math.exp(-1 / (0.003 * rate));
        }

        /** @param volume 0 to 1 */
        public void filter(short[] samples, boolean fm, double quality, double volume) {
            for (int i = 0; i < samples.length; i++) {
                if (hold-- <= 0) {  // a weak signal breaks up for moments
                    hold = (int) (rate * (0.02 + 0.06 * random.nextDouble()));
                    target = random.nextDouble() < (0.75 - quality) * 0.9 ? 0.05 : 1;
                }
                gain += (target - gain) * smooth;
                double x = samples[i] / 32768.0;
                bass += (x - bass) * low;
                treble1 += (x - bass - treble1) * high;
                treble2 += (treble1 - treble2) * high;
                double y = Math.tanh(2.6 * treble2) / 1.25;
                samples[i] = (short) (32767 * y * gain * voiceLevel(fm, quality) * volume);
            }
        }
    }

    /** The hiss. It ends with the short burst that every FM set gives when a transmission stops. */
    public static final class Hiss {
        private final SplittableRandom random = new SplittableRandom();
        private final double rate, smooth, high;
        private volatile boolean fm, open;
        private volatile double quality, volume;
        private boolean wasOpen;
        private double level, last, soft;
        private int tail;

        public Hiss(double rate) {
            this.rate = rate;
            smooth = 1 - Math.exp(-1 / (SMOOTH_SECONDS * rate));
            high = 1 - Math.exp(-2 * Math.PI * 3200 / rate);
        }

        public void set(boolean fm, boolean open, double quality, double volume) {
            this.fm = fm;
            this.quality = quality;
            this.volume = volume;
            this.open = open;
        }

        public float next() {
            boolean now = open;
            if (wasOpen && !now && fm) {
                tail = (int) (TAIL_SECONDS * rate);
            }
            wasOpen = now;
            double wanted = now ? hissLevel(fm, quality) : tail-- > 0 ? HISS : 0;
            level += (wanted * volume - level) * smooth;
            double white = random.nextDouble() * 2 - 1;
            soft += (white - soft) * high;
            double sound = soft - last * 0.6;  // less bass
            last = soft;
            return (float) Math.clamp(sound * level * 1.6, -1, 1);
        }
    }
}
