package tactcraft.telephone;

import java.util.Locale;

/** What one hears in a handset. European tones of an exchange: 425 Hz, told apart by their rhythm. */
public enum Tone {
    OFF(0, 0), DIAL(1, 0), RINGING(1, 4), BUSY(0.5, 0.5), ERROR(0.2, 0.2),
    /** Two modems meet. No exchange plays that. */
    CARRIER(1, 0);

    public static final double HERTZ = 425;

    /** Seconds of sound and of the pause after it. */
    public final double on, pause;

    Tone(double on, double pause) {
        this.on = on;
        this.pause = pause;
    }

    public boolean sounds(double seconds) { return on > 0 && seconds % (on + pause) < on; }

    /** Returns null for an unknown name. */
    static Tone byName(String name) {
        for (Tone tone : values()) {
            if (tone != CARRIER && tone.name().equals(name.toUpperCase(Locale.ROOT))) {
                return tone;
            }
        }
        return null;
    }
}
