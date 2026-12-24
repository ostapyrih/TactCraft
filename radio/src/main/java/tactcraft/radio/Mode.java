package tactcraft.radio;

/** How a signal is modulated: how wide it is and how much noise it survives. */
public enum Mode {
    /** Voice, single sideband on short wave. */
    SSB(3_000, 0, 0, 6, 4),
    /** Voice on CB. Fades into noise gradually. */
    AM(10_000, 0, 0, 10, 4),
    /** Voice on VHF and UHF, and analogue mobile phones. Clean until it suddenly is not. */
    FM(12_500, 0, 0, 8, 1.5),
    /** Packet radio through an ordinary FM set. */
    AFSK_1200(12_500, 1_200, 7, 0, 0),
    FSK_9600(20_000, 9_600, 4, 0, 0),
    /** One GSM carrier. Error correction makes about 9 dB enough. */
    GSM(200_000, 9_600, 11, 8, 0.8),
    /** Spread over most of the 902-928 MHz band. */
    WAVELAN(22_000_000, 2_000_000, 5, 0, 0),
    /** A jammer: noise over a megahertz. */
    NOISE(1_000_000, 0, 0, 0, 0);

    private final double bandwidth;
    private final double bitRate;
    /** How far the real receiver is from an ideal one, dB. */
    private final double lossDb;
    private final double voiceMiddleDb;
    private final double voiceSlopeDb;

    Mode(double bandwidth, double bitRate, double lossDb, double voiceMiddleDb, double voiceSlopeDb) {
        this.bandwidth = bandwidth;
        this.bitRate = bitRate;
        this.lossDb = lossDb;
        this.voiceMiddleDb = voiceMiddleDb;
        this.voiceSlopeDb = voiceSlopeDb;
    }

    /** Occupied bandwidth, Hz. */
    public double bandwidth() { return bandwidth; }

    public boolean carriesData() { return bitRate > 0; }

    /** How long a packet stays on the air. */
    public long microseconds(int bytes) {
        requireData();
        return Math.max(1, Math.round(bytes * 8e6 / bitRate));
    }

    /** Natural logarithm of the chance that this much of a packet arrives without a single wrong bit. */
    double logSuccess(double signalToNoise, double microseconds) {
        double energyPerBit = signalToNoise * bandwidth / bitRate * Math.pow(10, -lossDb / 10);
        double errorRate = 0.5 * Math.exp(-energyPerBit / 2);
        return microseconds * bitRate / 1e6 * Math.log1p(-errorRate);
    }

    /** Intelligibility of speech: 0 is only noise, 1 is clean. */
    public double voiceQuality(double sinrDb) {
        if (voiceSlopeDb == 0) {
            throw new IllegalStateException(this + " does not carry voice");
        }
        return 1 / (1 + Math.exp((voiceMiddleDb - sinrDb) / voiceSlopeDb));
    }

    void requireData() {
        if (!carriesData()) {
            throw new IllegalStateException(this + " does not carry packets");
        }
    }
}
