package tactcraft.mod.client;

import tactcraft.console.Simeiko;

/** Between the thread that computes a game and the one that plays its sound. */
final class GameSound {
    static final int PIECE_MILLIS = 40;
    /** More than this is thrown away, or the sound would come later and later. */
    private static final int MOST = Simeiko.SOUND_RATE * 120 / 1000, FADE = 240;
    private final float[] ring = new float[1 << 14];
    private int read, size;
    private float loudness, last;

    synchronized void setLoudness(float loudness) { this.loudness = loudness; }

    synchronized void add(float[] samples) {
        for (float sample : samples) {
            if (size < ring.length) {
                ring[read + size++ & ring.length - 1] = sample;
            }
        }
        if (size > MOST * 2) {
            read = read + size - MOST & ring.length - 1;
            size = MOST;
        }
    }

    /** What is missing fades out, or it would crack. */
    synchronized void take(float[] piece) {
        for (int i = 0; i < piece.length; i++) {
            if (size > 0) {
                last = ring[read];
                read = read + 1 & ring.length - 1;
                size--;
            } else {
                last -= last / FADE;
            }
            piece[i] = Math.clamp(last * loudness, -1, 1);
        }
    }
}
