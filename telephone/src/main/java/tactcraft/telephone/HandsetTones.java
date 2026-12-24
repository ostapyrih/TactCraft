package tactcraft.telephone;

/** Makes the sounds of a handset sample by sample. One thread may change what plays while another one reads. */
public final class HandsetTones {
    private static final double LOUDNESS = 0.12, KEY_SECONDS = 0.15, FADE_SECONDS = 0.005;
    private static final String KEYS = "123A456B789C*0#D";
    private static final int[] LOW = {697, 770, 852, 941}, HIGH = {1209, 1336, 1477, 1633};

    private final double rate;
    private volatile Tone wanted = Tone.OFF;
    private volatile int pressed = -1;
    private Tone tone = Tone.OFF;
    private long position;
    private int key;
    private int keyLeft;
    private long clock;
    private double level;
    private double noise;

    public HandsetTones(double rate) {
        this.rate = rate;
    }

    public void play(Tone tone) { wanted = tone; }

    /** A push button: two tones at once. */
    public void press(char name) { pressed = KEYS.indexOf(name); }

    /** The next sample, -1 to 1. */
    public double next() {
        if (wanted != tone) {
            tone = wanted;
            position = 0;
        }
        if (pressed >= 0) {
            key = pressed;
            pressed = -1;
            keyLeft = (int) (KEY_SECONDS * rate);
        }
        clock++;
        position++;
        double target, sample;
        if (keyLeft > 0) {
            keyLeft--;
            sample = (wave(LOW[key / 4]) + wave(HIGH[key % 4])) / 2;
            target = 1;
        } else {
            sample = tone == Tone.CARRIER ? carrier(position / rate) : wave(Tone.HERTZ);
            target = tone.sounds(position / rate) ? 1 : 0;
        }
        level += (target - level) / (FADE_SECONDS * rate);  // no clicks
        return sample * level * LOUDNESS;
    }

    /** The answering modem whistles, both try their tones, and then it is all noise. */
    private double carrier(double seconds) {
        if (seconds < 1.2) {
            return wave(2100);
        }
        if (seconds < 1.8) {
            return (wave(1200) + wave(seconds % 0.1 < 0.05 ? 2250 : 1650)) / 2;
        }
        noise += (Math.random() * 2 - 1 - noise) * 0.35;
        return noise * 0.8 + (seconds < 2.4 ? wave(1800) * 0.3 : 0);
    }

    private double wave(double hertz) { return Math.sin(2 * Math.PI * hertz * clock / rate); }
}
