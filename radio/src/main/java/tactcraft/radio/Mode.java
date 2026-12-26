package tactcraft.radio;

/** How a signal is modulated: how wide it is and how much noise it survives. */
public enum Mode {
    /** Voice, single sideband on short wave. */
    SSB(Modulation.SSB, Sound.SPEECH, 3_000, 0, 0, 6, 4),
    /** Voice on CB. Fades into noise gradually. */
    AM(Modulation.AM, Sound.SPEECH, 10_000, 0, 0, 10, 4),
    /** Voice on VHF and UHF, and analogue mobile phones. Clean until it suddenly is not. */
    FM(Modulation.FM, Sound.SPEECH, 12_500, 0, 0, 8, 1.5),
    /** Packet radio through an ordinary FM set. */
    AFSK_1200(Modulation.FM, Sound.TONES, 12_500, 1_200, 7, 0, 0),
    FSK_9600(Modulation.FM, Sound.NOISE, 20_000, 9_600, 4, 0, 0),
    /** One GSM carrier. Error correction makes about 9 dB enough. */
    GSM(Modulation.WIDE, Sound.NOISE, 200_000, 9_600, 11, 8, 0.8),
    /** Spread over most of the 902-928 MHz band. */
    WAVELAN(Modulation.WIDE, Sound.NOISE, 22_000_000, 2_000_000, 5, 0, 0),
    /** A jammer: noise over a megahertz. */
    NOISE(Modulation.WIDE, Sound.NOISE, 1_000_000, 0, 0, 0, 0);

    /** How the sound is put on the carrier. A voice set brings out whatever comes in its own way, whoever sends it. */
    public enum Modulation {
        SSB, AM, FM,
        /** Far wider than the channel of a voice set, which gets only a slice of noise from it. */
        WIDE
    }

    /** What has been put on the carrier. */
    public enum Sound {
        SPEECH,
        /** The two tones of a modem, which an ordinary FM set plays like any other sound. */
        TONES,
        /** To the ear like the hiss of an empty channel. */
        NOISE
    }

    private final Modulation modulation;
    private final Sound sound;
    private final double bandwidth;
    private final double bitRate;
    /** How far the real receiver is from an ideal one, dB. */
    private final double lossDb;
    private final double voiceMiddleDb;
    private final double voiceSlopeDb;

    Mode(Modulation modulation, Sound sound, double bandwidth, double bitRate, double lossDb, double voiceMiddleDb, double voiceSlopeDb) {
        this.modulation = modulation;
        this.sound = sound;
        this.bandwidth = bandwidth;
        this.bitRate = bitRate;
        this.lossDb = lossDb;
        this.voiceMiddleDb = voiceMiddleDb;
        this.voiceSlopeDb = voiceSlopeDb;
    }

    /** Occupied bandwidth, Hz. */
    public double bandwidth() { return bandwidth; }

    public Sound sound() { return sound; }

    /** Whether a receiver for this mode gets something out of the other one: a modem only its own packets, a voice set any sound. */
    boolean demodulates(Mode other) {
        return other == this || sound == Sound.SPEECH && modulation != Modulation.WIDE && other.modulation == modulation;
    }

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
