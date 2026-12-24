package tactcraft.radio;

/** What stands in the way. Losses are per block, chosen for play: a real wall is not ten metres thick. */
public enum Material {
    AIR(0, 0), GLASS(0.3, 0.4), FOLIAGE(0.3, 0.6), WOOD(1, 0.4), STONE(4, 0.35), EARTH(6, 0.35), WATER(12, 0.4),
    METAL(25, 0.1);

    private final double lossAt100Mhz;
    private final double growth;

    Material(double lossAt100Mhz, double growth) {
        this.lossAt100Mhz = lossAt100Mhz;
        this.growth = growth;
    }

    /** Higher frequencies get through less well. */
    double loss(double mhz) { return lossAt100Mhz * Math.pow(mhz / 100, growth); }
}
