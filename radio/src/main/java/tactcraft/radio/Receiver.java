package tactcraft.radio;

import java.util.function.Consumer;

/** A receiver listening on one frequency. */
public final class Receiver {
    final Site site;
    final Mode mode;
    final double noiseFigureDb;
    final Consumer<Packet> onPacket;
    Antenna antenna;
    double mhz;
    int slot = Transmission.ALL_SLOTS;
    Site filtered;

    Receiver(Site site, Antenna antenna, Mode mode, double mhz, double noiseFigureDb, Consumer<Packet> onPacket) {
        this.site = site;
        this.antenna = antenna;
        this.mode = mode;
        this.mhz = mhz;
        this.noiseFigureDb = noiseFigureDb;
        this.onPacket = onPacket;
    }

    public Site site() { return site; }

    public Mode mode() { return mode; }

    public double mhz() { return mhz; }

    public void tune(double mhz) { this.mhz = mhz; }

    /** Puts in a filter that keeps out the transmitter of the same station, as a repeater needs. */
    public void keepOut(Site transmitter) { filtered = transmitter; }

    /** Listens only to one GSM time slot. */
    public void selectSlot(int slot) { this.slot = slot; }

    public void setAntenna(Antenna antenna) { this.antenna = antenna; }

    /** Near enough to the frequency, and something this receiver brings out. */
    boolean understands(Transmission t) {
        return mode.demodulates(t.mode) && Math.abs(t.mhz - mhz) * 1e6 <= mode.bandwidth() / 4 && sharesSlot(t);
    }

    boolean sharesSlot(Transmission t) {
        return slot == t.slot || slot == Transmission.ALL_SLOTS || t.slot == Transmission.ALL_SLOTS;
    }

    /** A packet that arrived intact. */
    public record Packet(Transmission transmission, double signalDbm) {
        public Object content() { return transmission.content; }
    }
}
