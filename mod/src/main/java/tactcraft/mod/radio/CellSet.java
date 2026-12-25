package tactcraft.mod.radio;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReferenceArray;
import tactcraft.radio.Antenna;
import tactcraft.radio.CellChannel;
import tactcraft.radio.Decibels;
import tactcraft.radio.Point;
import tactcraft.radio.Receiver;
import tactcraft.radio.Reception;
import tactcraft.radio.Transmission;

/**
 * The radio of one sector of a tower. Slot 0 is always on the air and tells telephones that the cell is there.
 * The public methods are for the server thread.
 */
public final class CellSet extends Airwaves.Placed {
    private static final double NOISE_FIGURE_DB = 4;

    private final Airwaves air;
    private final Antenna antenna;
    private final boolean gsm;
    private final int channel;
    private final double powerDbm;
    private final Object owner;
    /** Signal above noise from the telephone in each slot, dB. */
    private final AtomicReferenceArray<Float> heard;
    /** Taken slots. Only the server thread touches it. */
    private final boolean[] taken;

    // Only the radio thread touches these.
    private final Receiver[] receivers;
    private final MobileSet[] mobiles;
    /** For GSM by carrier, for the first generation by slot. */
    private final Transmission[] transmissions;

    CellSet(Airwaves air, Point position, Antenna antenna, boolean gsm, int channel, int carriers, double watts, Object owner) {
        air.super(position);
        this.air = air;
        this.antenna = antenna;
        this.gsm = gsm;
        this.channel = channel;
        this.owner = owner;
        powerDbm = Decibels.fromWatts(watts);
        int slots = carriers * CellChannel.SLOTS;
        taken = new boolean[slots];
        heard = new AtomicReferenceArray<>(slots);
        receivers = new Receiver[slots];
        mobiles = new MobileSet[slots];
        transmissions = new Transmission[slots];
    }

    public Object owner() { return owner; }

    public boolean isGsm() { return gsm; }

    CellChannel channel(int slot) { return CellChannel.of(gsm, channel, slot); }

    /** Takes a free slot. Returns -1 when there is none. */
    public int take() {
        for (int slot = 1; slot < taken.length; slot++) {
            if (!taken[slot]) {
                taken[slot] = true;
                return slot;
            }
        }
        return -1;
    }

    public void free(int slot) { taken[slot] = false; }

    public int busySlots() {
        int busy = 0;
        for (boolean slot : taken) {
            busy += slot ? 1 : 0;
        }
        return busy;
    }

    /** Slots for conversations. */
    public int capacity() { return taken.length - 1; }

    /** How well the tower hears the telephone in a slot, dB above noise. */
    double heard(int slot) {
        Float level = heard.get(slot);
        return level == null ? Double.NEGATIVE_INFINITY : level;
    }

    // ---- The radio thread ----

    @Override
    void start() {
        air.cells.add(this);
        send(0);
    }

    @Override
    void end() {
        air.cells.remove(this);
        for (Transmission transmission : transmissions) {
            if (transmission != null) {
                air.ether.stop(transmission, air.ether.now());
            }
        }
    }

    private int transmitter(int slot) { return gsm ? slot / CellChannel.SLOTS : slot; }

    private void send(int slot) {
        int index = transmitter(slot);
        if (transmissions[index] == null) {
            CellChannel c = channel(slot);
            transmissions[index] = air.ether.start(site, antenna, c.mode(), c.downlink(), powerDbm, Transmission.ALL_SLOTS, air.ether.now(), this);
        }
    }

    /** Whom the tower sends on a frequency, or null. */
    UUID speaker(double mhz) {
        for (int slot = 0; slot < mobiles.length; slot++) {
            if (!gsm && mobiles[slot] != null && Math.abs(channel(slot).downlink() - mhz) < 0.0125) {
                return mobiles[slot].partner();
            }
        }
        return null;
    }

    void open(int slot, MobileSet mobile) {
        CellChannel c = channel(slot);
        Receiver receiver = air.ether.addReceiver(site, antenna, c.mode(), c.uplink(), NOISE_FIGURE_DB);
        receiver.selectSlot(c.timeSlot());
        receivers[slot] = receiver;
        mobiles[slot] = mobile;
        heard.set(slot, null);
        send(slot);
    }

    void close(int slot, MobileSet mobile) {
        if (mobiles[slot] != mobile) {
            return;  // somebody else has it already
        }
        receivers[slot] = null;
        mobiles[slot] = null;
        int index = transmitter(slot);
        boolean used = index == 0;
        for (int i = 0; i < mobiles.length; i++) {
            used |= mobiles[i] != null && transmitter(i) == index;
        }
        if (!used && transmissions[index] != null) {
            air.ether.stop(transmissions[index], air.ether.now());
            transmissions[index] = null;
        }
    }

    @Override
    void work() {
        for (int slot = 0; slot < receivers.length; slot++) {
            if (receivers[slot] != null) {
                Reception reception = air.ether.listen(receivers[slot]);
                boolean mine = reception.strongest() != null && reception.strongest().content() == mobiles[slot];
                heard.set(slot, mine ? (float) reception.sinrDb() : Float.NEGATIVE_INFINITY);
            }
        }
    }
}
