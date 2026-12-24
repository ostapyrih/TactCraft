package tactcraft.radio;

/** Powers add up in milliwatts, gains and losses in decibels. */
public final class Decibels {
    private static final double PER_NEPER = 10 / Math.log(10);

    private Decibels() { }

    public static double toMilliwatts(double dbm) { return Math.exp(dbm / PER_NEPER); }

    public static double fromMilliwatts(double milliwatts) { return PER_NEPER * Math.log(milliwatts); }

    public static double fromWatts(double watts) { return fromMilliwatts(watts * 1000); }

    static double log(double ratio) { return PER_NEPER * Math.log(ratio); }
}
