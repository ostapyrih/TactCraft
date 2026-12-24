package tactcraft.radio;

/**
 * @param gainDbi gain in the best direction, on the frequency it was cut for
 * @param mhz the frequency it was cut for
 * @param azimuth compass bearing it points to
 * @param beamwidth angle over which it loses less than 3 dB; 360 for an antenna without direction
 * @param frontToBackDb how much weaker it is backwards
 */
public record Antenna(double gainDbi, double mhz, double azimuth, double beamwidth, double frontToBackDb) {
    private static final double WORST_MISMATCH_DB = 30;

    public static Antenna whip(double gainDbi, double mhz) { return new Antenna(gainDbi, mhz, 0, 360, 0); }

    public static Antenna beam(double gainDbi, double mhz, double azimuth, double beamwidth) {
        return new Antenna(gainDbi, mhz, azimuth, beamwidth, 25);
    }

    public Antenna pointedAt(double bearing) { return new Antenna(gainDbi, mhz, bearing, beamwidth, frontToBackDb); }

    double gain(double frequency, double bearing) {
        double gain = bestGain(frequency);
        if (beamwidth < 360) {
            double off = Math.IEEEremainder(bearing - azimuth, 360) / beamwidth;
            gain -= Math.min(12 * off * off, frontToBackDb);
        }
        return gain;
    }

    /** An antenna of the wrong length radiates badly. Five percent off costs nothing. */
    double bestGain(double frequency) {
        double octaves = Math.abs(Math.log(frequency / mhz) / Math.log(2));
        return gainDbi - Math.min(WORST_MISMATCH_DB, Math.max(0, octaves - 0.07) * 20);
    }
}
