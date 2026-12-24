package tactcraft.mod.walkie;

import tactcraft.radio.Antenna;
import tactcraft.radio.Mode;

/** The three kinds of walkie-talkie and their channels. */
public enum Band {
    CB(Mode.AM, 4, -5, 27.185, 18, 40),
    VHF(Mode.FM, 5, -3, 145, 60, 81),
    UHF(Mode.FM, 5, -1, 435, 140, 401);

    /** Channels of citizens' band in units of 5 kHz above 26.965 MHz. The gaps belong to model aircraft, and 23 to 25 are out of order. */
    private static final int[] CB_STEPS = {0, 2, 4, 8, 10, 12, 14, 18, 20, 22, 24, 28, 30, 32, 34, 38, 40, 42, 44, 48,
            50, 52, 58, 54, 56, 60, 62, 64, 66, 68, 70, 72, 74, 76, 78, 80, 82, 84, 86, 88};

    private final Mode mode;
    private final double watts;
    private final Antenna antenna;
    private final int usual;
    private final int channels;

    Band(Mode mode, double watts, double gain, double middle, int usual, int channels) {
        this.mode = mode;
        this.watts = watts;
        this.antenna = Antenna.whip(gain, middle);
        this.usual = usual;
        this.channels = channels;
    }

    public Mode mode() { return mode; }

    public boolean isFm() { return mode == Mode.FM; }

    public double watts() { return watts; }

    Antenna antenna() { return antenna; }

    /** How far below its output the input of a repeater is, in channels: 600 kHz on VHF, 7.6 MHz on UHF. */
    private int shift() { return this == VHF ? 24 : 304; }

    public boolean hasRepeaters() { return this != CB; }

    /** Whether a repeater can send on this channel, which needs an input inside the band. */
    public boolean canRepeat(int channel) { return hasRepeaters() && channel >= shift() && channel < channels; }

    /** Where the repeater that sends on this channel listens; the channel itself where there can be none. */
    public double inputMhz(int channel) { return mhz(canRepeat(channel) ? channel - shift() : channel); }

    /** The channel at this frequency, or -1. */
    public int channelAt(double mhz) {
        for (int i = 0; i < channels; i++) {
            if (Math.abs(mhz(i) - mhz) < 0.001) {
                return i;
            }
        }
        return -1;
    }

    /** The channel of a new set, counted from 0. */
    int usualChannel() { return usual; }

    public int channels() { return channels; }

    public double mhz(int channel) {
        return switch (this) {
            case CB -> 26.965 + CB_STEPS[channel] * 0.005;
            case VHF -> 144 + channel * 0.025;
            case UHF -> 430 + channel * 0.025;
        };
    }
}
