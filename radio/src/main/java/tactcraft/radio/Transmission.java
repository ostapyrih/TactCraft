package tactcraft.radio;

/** Something on the air. */
public final class Transmission {
    /** Uses the channel all the time, not one of the eight GSM time slots. */
    public static final int ALL_SLOTS = -1;
    static final long UNTIL_STOPPED = Long.MAX_VALUE;

    final Site site;
    final Antenna antenna;
    final Mode mode;
    final double mhz;
    final double powerDbm;
    final int slot;
    final Object content;
    final long start;
    long end;

    Transmission(Site site, Antenna antenna, Mode mode, double mhz, double powerDbm, int slot, Object content,
                 long start, long end) {
        this.site = site;
        this.antenna = antenna;
        this.mode = mode;
        this.mhz = mhz;
        this.powerDbm = powerDbm;
        this.slot = slot;
        this.content = content;
        this.start = start;
        this.end = end;
    }

    public Site site() { return site; }

    public double mhz() { return mhz; }

    public Mode mode() { return mode; }

    /** The packet, or whatever the sender attached: a call, the name of a cell. */
    public Object content() { return content; }

    public long start() { return start; }

    /** When it leaves the air, in microseconds. */
    public long end() { return end; }

    boolean isOnAir(long time) { return start <= time && time < end; }
}
