package tactcraft.telephone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SoundTest {
    private static final int RATE = 48_000;

    /** How much of a frequency is in the samples. */
    private static double part(double[] samples, double hertz) {
        double re = 0, im = 0;
        for (int i = 0; i < samples.length; i++) {
            re += samples[i] * Math.cos(2 * Math.PI * hertz * i / RATE);
            im += samples[i] * Math.sin(2 * Math.PI * hertz * i / RATE);
        }
        return 2 * Math.hypot(re, im) / samples.length;
    }

    private static double[] read(HandsetTones tones, double seconds) {
        double[] samples = new double[(int) (seconds * RATE)];
        for (int i = 0; i < samples.length; i++) {
            samples[i] = tones.next();
        }
        return samples;
    }

    @Test
    void playsTonesAndKeys() {
        HandsetTones tones = new HandsetTones(RATE);
        assertEquals(0, part(read(tones, 0.1), 425), 1e-6);
        tones.play(Tone.BUSY);
        assertTrue(part(read(tones, 0.4), 425) > 0.1);
        read(tones, 0.15);
        assertTrue(part(read(tones, 0.3), 425) < 0.01, "the pause of the busy tone");
        tones.play(Tone.OFF);
        tones.press('5');
        double[] five = read(tones, 0.15);
        assertTrue(part(five, 770) > 0.04 && part(five, 1336) > 0.04);
        assertTrue(part(five, 697) < 0.01);
        assertTrue(part(read(tones, 0.2), 770) < 0.02);
    }

    @Test
    void lineCutsBassAndTreble() {
        double[] gain = new double[3];
        int[] hertz = {80, 1000, 9000};
        for (int n = 0; n < 3; n++) {
            short[] samples = new short[RATE / 2];
            for (int i = 0; i < samples.length; i++) {
                samples[i] = (short) (3000 * Math.sin(2 * Math.PI * hertz[n] * i / RATE));
            }
            new LineFilter(RATE).filter(samples);
            double[] out = new double[samples.length];
            for (int i = 0; i < out.length; i++) {
                out[i] = samples[i];
            }
            gain[n] = part(out, hertz[n]) / 3000;
        }
        assertTrue(gain[1] > 1 && gain[1] < 2, "speech passes: " + gain[1]);
        assertTrue(gain[0] < 0.05 && gain[2] < 0.1, "bass " + gain[0] + ", treble " + gain[2]);
    }
}
