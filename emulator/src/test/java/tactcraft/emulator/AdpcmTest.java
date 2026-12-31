package tactcraft.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AdpcmTest {
    @Test
    void halfTheSizeAndNearlyTheSame() {
        for (double hz : new double[] {200, 1000, 3000}) {
            byte[] samples = new byte[551];
            for (int i = 0; i < samples.length; i++) {
                samples[i] = (byte) (128 + 90 * Math.sin(i * hz * 2 * Math.PI / 11025));
            }
            byte[] packed = Adpcm.pack(samples);
            assertEquals(2 + 276, packed.length);
            short[] back = Adpcm.unpack(packed, samples.length);
            assertEquals(samples.length, back.length);
            double wrong = 0, whole = 0;
            for (int i = 0; i < back.length; i++) {
                double wanted = ((samples[i] & 0xFF) - 128) * 256.0;
                wrong += Math.pow(back[i] - wanted, 2);
                whole += wanted * wanted;
            }
            double decibels = 10 * Math.log10(whole / wrong);
            assertTrue(decibels > 18, hz + " Hz: noise only " + decibels + " dB below");
        }
    }

    @Test
    void emptyAndDamaged() {
        assertEquals(0, Adpcm.unpack(Adpcm.pack(new byte[0]), 0).length);
        assertEquals(6, Adpcm.unpack(new byte[] {0, 127, -1, -1, -1}, 5000).length);
        assertEquals(0, Adpcm.unpack(new byte[0], 5000).length);
    }
}
