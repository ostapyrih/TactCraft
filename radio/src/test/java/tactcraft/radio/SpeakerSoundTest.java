package tactcraft.radio;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SpeakerSoundTest {
    private static final int RATE = 48_000;

    private static double voice(double hertz, boolean fm, double quality) {
        SpeakerSound.Voice voice = new SpeakerSound.Voice(RATE);
        short[] samples = new short[2 * RATE];
        for (int i = 0; i < samples.length; i++) {
            samples[i] = (short) (6000 * Math.sin(2 * Math.PI * hertz * i / RATE));
        }
        voice.filter(samples, fm, quality, 1);
        double sum = 0;
        for (short s : samples) {
            sum += (double) s * s;
        }
        return Math.sqrt(sum / samples.length);
    }

    private static double hiss(SpeakerSound.Hiss hiss, double seconds) {
        double sum = 0;
        int count = (int) (seconds * RATE);
        for (int i = 0; i < count; i++) {
            double x = hiss.next();
            sum += x * x;
        }
        return Math.sqrt(sum / count);
    }

    @Test
    void voiceIsNarrowAndBreaksUp() {
        double clear = voice(1000, true, 1);
        assertTrue(clear > 3000);
        assertTrue(voice(60, true, 1) < clear / 3);
        assertTrue(voice(9000, true, 1) < clear / 3);
        assertTrue(voice(1000, true, 0.3) < clear * 0.8);
    }

    @Test
    void goodSignalSilencesTheHiss() {
        SpeakerSound.Hiss hiss = new SpeakerSound.Hiss(RATE);
        assertTrue(hiss(hiss, 0.2) == 0);
        hiss.set(true, true, false, 0, 1);
        hiss(hiss, 0.2);
        double noise = hiss(hiss, 0.5);
        assertTrue(noise > 0.02, "noise " + noise);
        hiss.set(true, true, false, 1, 1);
        hiss(hiss, 0.3);
        assertTrue(hiss(hiss, 0.2) < noise / 50);
        hiss.set(true, false, false, 0, 1);
        assertTrue(hiss(hiss, 0.09) > noise / 2);  // the tail
        hiss(hiss, 0.3);
        assertTrue(hiss(hiss, 0.2) < noise / 50);
        hiss.set(false, true, false, 1, 1);
        hiss(hiss, 0.3);
        assertTrue(hiss(hiss, 0.2) > noise / 20);  // AM always hisses a little
    }

    @Test
    void packetsAreHeardAsTones() {
        SpeakerSound.Hiss speaker = new SpeakerSound.Hiss(RATE);
        speaker.set(true, true, true, 1, 1);
        hiss(speaker, 0.2);
        assertTrue(hiss(speaker, 0.5) > 0.1);
        speaker.set(true, true, false, 1, 1);
        hiss(speaker, 0.3);
        assertTrue(hiss(speaker, 0.2) < 0.001, "a silent carrier");
    }
}
