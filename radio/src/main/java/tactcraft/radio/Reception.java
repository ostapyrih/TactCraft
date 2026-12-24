package tactcraft.radio;

/**
 * What a receiver hears at one moment.
 *
 * @param strongest the transmission it locks on to, or null when only noise is left
 * @param signalDbm strength of that transmission
 * @param sinrDb how far it stands above noise and all other transmissions together
 */
public record Reception(Transmission strongest, double signalDbm, double sinrDb) {
    static final Reception NOTHING = new Reception(null, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY);

    /** Intelligibility of speech, 0 to 1. The client turns it into hiss and distortion. */
    public double voiceQuality() { return strongest == null ? 0 : strongest.mode.voiceQuality(sinrDb); }
}
