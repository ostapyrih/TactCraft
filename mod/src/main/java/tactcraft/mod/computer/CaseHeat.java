package tactcraft.mod.computer;

/**
 * Temperature inside a case. All electricity taken by the parts becomes heat; the fans carry it out.
 * An XT in a room settles about 12 degrees above it and needs a few minutes for that.
 */
public final class CaseHeat {
    /** Above this, memory starts to lose bits now and then, C. */
    public static final double UNSTABLE = 55;
    /** Above this the computer stops, C. */
    public static final double LIMIT = 70;
    /** A computer that stopped must cool down to this before it starts again, C. */
    public static final double RESTART = 60;

    private static final double CAPACITY = 1000;  // J/K
    private static final double POWER_SUPPLY_FAN = 7, CASE_FAN = 5, NO_FAN = 4;  // W/K
    private static final double ULTRA_WARM = 30, PER_NEIGHBOUR = 3;

    private double celsius = Double.NaN;

    /** NaN until the first {@link #step}. */
    public double celsius() { return celsius; }

    public void set(double value) { celsius = value; }

    /** @param openSides free sides of the case, of five; without two of them the air has no way through */
    public void step(double seconds, double watts, double ambient, boolean on, boolean caseFan, int openSides) {
        if (Double.isNaN(celsius)) {
            celsius = ambient;
        }
        double cooling = (on ? POWER_SUPPLY_FAN + (caseFan ? CASE_FAN : 0) : NO_FAN)
                * (openSides >= 2 ? 1 : openSides == 1 ? 0.5 : 0.2);
        double target = ambient + watts / cooling;
        celsius += (target - celsius) * -Math.expm1(-cooling * seconds / CAPACITY);
    }

    /**
     * Temperature of the air that goes in, C.
     *
     * @param biome the game's temperature: 0 in snow, 0.8 in plains, 2 in a desert
     * @param neighbours running computers right beside this one
     */
    public static double ambient(double biome, boolean ultraWarm, int neighbours) {
        return 5 + 17.5 * Math.clamp(biome, -0.5, 2) + (ultraWarm ? ULTRA_WARM : 0) + PER_NEIGHBOUR * neighbours;
    }

    /** Chance that something goes wrong within a second. */
    public double faultChance() {
        double excess = (celsius - UNSTABLE) / (LIMIT - UNSTABLE);
        return excess > 0 ? 0.01 + 0.5 * excess * excess : 0;
    }
}
