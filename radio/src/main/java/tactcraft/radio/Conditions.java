package tactcraft.radio;

/**
 * Things in the sky that matter to radio.
 *
 * @param sun height of the sun: 0 at night, 1 at noon
 */
public record Conditions(double sun, boolean thunderstorm) {
    private static final double LAYER_KM = 300;
    private static final double LONGEST_HOP_KM = 3500;

    public Conditions {
        if (!(sun >= 0 && sun <= 1)) {
            throw new IllegalArgumentException("sun " + sun);
        }
    }

    /** Noise that comes in through the antenna, as a multiple of thermal noise (the curves of ITU-R P.372). */
    double outsideNoise(double mhz) {
        double decade = Math.log10(mhz);
        double noise = Math.pow(10, (67.2 - 27.7 * decade) / 10) + Math.pow(10, (52 - 23 * decade) / 10);
        if (thunderstorm) {
            noise += Math.pow(10, (100 - 45 * decade) / 10);
        }
        return noise;
    }

    /**
     * Loss of the way over the ionosphere, or infinity above short wave. Steep rays pass through the layer unless
     * the frequency is low, so there is a silent zone around the transmitter; by day low frequencies are absorbed.
     */
    double skyLoss(double mhz, double km) {
        if (mhz > 30) {
            return Double.POSITIVE_INFINITY;
        }
        int hops = (int) Math.ceil(Math.max(km, 1) / LONGEST_HOP_KM);
        double half = km / hops / 2;
        double way = 2 * Math.hypot(half, LAYER_KM);
        double obliquity = way / 2 / LAYER_KM;
        double critical = 4 + 5 * sun;
        // The curved Earth keeps rays from getting flatter than this.
        double highest = critical * Math.min(obliquity, 3.4);
        double tooHigh = Math.max(0, mhz / highest - 1) * 150;
        double absorption = 677 * Math.pow(sun, 0.881) * Math.min(obliquity, 5) / (Math.pow(mhz + 1.2, 1.98) + 10.2);
        double free = 32.4 + 20 * Math.log10(mhz) + 20 * Math.log10(way * hops);
        return free + tooHigh + hops * (absorption + 3) + 6;
    }
}
