package tactcraft.mod.radio;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import tactcraft.radio.Antenna;
import tactcraft.radio.CellChannel;
import tactcraft.radio.Decibels;
import tactcraft.radio.Mode;
import tactcraft.radio.Point;
import tactcraft.radio.Receiver;
import tactcraft.radio.Reception;
import tactcraft.radio.Transmission;

/** The radio of a mobile telephone. It looks for cells all the time and transmits only on a slot that it was given. */
public final class MobileSet extends Airwaves.Placed {
    private static final double NOISE_FIGURE_DB = 9;
    private static final int LOOK_INTERVAL = 20, LISTEN_INTERVAL = 4, MOST = 6;
    /** What speech and signalling need. */
    private static final double USABLE = 0.5;

    /**
     * A cell that it understands.
     *
     * @param dbm strength of its signal
     */
    public record Seen(CellSet cell, double dbm) { }

    private final Airwaves air;
    private final Antenna antenna;
    private final Boolean gsm;
    private final double powerDbm;
    private volatile List<Seen> seen = List.of();
    private volatile double heard = Double.NEGATIVE_INFINITY;
    private volatile CellSet cell;
    private int slot;
    /** Who talks into it, and whom its owner hears. */
    private volatile UUID speaker, partner;

    // Only the radio thread touches these.
    private Receiver wide, narrow, link;
    private Transmission transmission;
    private int ticks;

    MobileSet(Airwaves air, Point position, Antenna antenna, Boolean gsm, double watts) {
        air.super(position);
        this.air = air;
        this.antenna = antenna;
        this.gsm = gsm;
        powerDbm = Decibels.fromWatts(watts);
    }

    /** The cells around, strongest first. */
    public List<Seen> seen() { return seen; }

    /** Starts to transmit on a slot that was taken for it, instead of the one before. */
    public void use(CellSet next, int nextSlot) {
        CellSet before = cell;
        int slotBefore = slot;
        cell = next;
        slot = nextSlot;
        heard = Double.NEGATIVE_INFINITY;
        air.tasks.add(() -> {
            stop(before, slotBefore);
            if (next == null) {
                return;
            }
            CellChannel c = next.channel(nextSlot);
            next.open(nextSlot, this);
            transmission = air.ether.start(site, antenna, c.mode(), c.uplink(), powerDbm, c.timeSlot(), air.ether.now(), this);
            link = air.ether.addReceiver(site, antenna, c.mode(), c.downlink(), NOISE_FIGURE_DB);
            link.selectSlot(c.timeSlot());
        });
    }

    /** Says whose voices go over its channel, or nulls. */
    public void say(UUID speaker, UUID partner) {
        this.speaker = speaker;
        this.partner = partner;
    }

    /** Whom somebody hears who listens in, or null. Nobody understands the bits of GSM. */
    UUID speaker() { return cell == null || cell.isGsm() ? null : speaker; }

    UUID partner() { return partner; }

    /** Whether both sides have had time to listen since {@link #use}. */
    public boolean isMeasured() { return cell != null && cell.heard(slot) != Double.NEGATIVE_INFINITY && heard != Double.NEGATIVE_INFINITY; }

    /** Intelligibility of the worse direction, 0 to 1. */
    public double quality() {
        if (cell == null) {
            return 0;
        }
        Mode mode = cell.isGsm() ? Mode.GSM : Mode.FM;
        return mode.voiceQuality(Math.max(-99, Math.min(heard, cell.heard(slot))));
    }

    // ---- The radio thread ----

    private void stop(CellSet before, int slotBefore) {
        if (transmission != null) {
            air.ether.stop(transmission, air.ether.now());
            transmission = null;
            link = null;
            before.close(slotBefore, this);
        }
    }

    @Override
    void start() {
        wide = air.ether.addReceiver(site, antenna, Mode.GSM, 940, NOISE_FIGURE_DB);
        narrow = air.ether.addReceiver(site, antenna, Mode.FM, 940, NOISE_FIGURE_DB);
        ticks = (int) (Math.random() * LOOK_INTERVAL);  // not all at once
        look();
    }

    @Override
    void end() {
        CellSet last = cell;
        stop(last, slot);
    }

    @Override
    void work() {
        ticks++;
        if (ticks % LOOK_INTERVAL == 0) {
            look();
        }
        if (link != null && ticks % LISTEN_INTERVAL == 0) {
            Reception reception = air.ether.listen(link);
            heard = reception.strongest() != null && reception.strongest().content() instanceof CellSet ? reception.sinrDb() : -99;
        }
    }

    private void look() {
        List<Seen> found = new ArrayList<>();
        for (CellSet candidate : air.cells) {
            if (gsm != null && gsm != candidate.isGsm()) {
                continue;
            }
            Receiver receiver = candidate.isGsm() ? wide : narrow;
            receiver.tune(candidate.channel(0).downlink());
            Reception reception = air.ether.listen(receiver);
            if (reception.strongest() != null && reception.strongest().content() == candidate && reception.voiceQuality() > USABLE) {
                found.add(new Seen(candidate, reception.signalDbm()));
            }
        }
        found.sort(Comparator.comparingDouble(Seen::dbm).reversed());
        seen = List.copyOf(found.subList(0, Math.min(MOST, found.size())));
    }
}
