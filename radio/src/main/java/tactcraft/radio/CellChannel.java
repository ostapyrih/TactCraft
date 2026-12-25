package tactcraft.radio;

/**
 * A channel of a cell in the 900 MHz band. The first generation cuts the 200 kHz of a carrier into eight narrow FM
 * channels, GSM into eight time slots. The tower sends 45 MHz above the telephone.
 *
 * @param number of the carrier, 1 to 124
 * @param slot 0 to 7
 */
public record CellChannel(boolean gsm, int number, int slot) {
    public static final int CARRIERS = 124, SLOTS = 8;
    private static final double SPLIT = 45;

    /** The carrier that a cell uses as its n-th, two apart so that they do not disturb each other. */
    public static CellChannel of(boolean gsm, int first, int slot) {
        return new CellChannel(gsm, (first - 1 + slot / SLOTS * 2) % CARRIERS + 1, slot % SLOTS);
    }

    public Mode mode() { return gsm ? Mode.GSM : Mode.FM; }

    /** Where the telephone sends, MHz. */
    public double uplink() { return 890 + 0.2 * number + (gsm ? 0 : (slot - 3.5) * 0.025); }

    /** Where the tower sends, MHz. */
    public double downlink() { return uplink() + SPLIT; }

    public int timeSlot() { return gsm ? slot : Transmission.ALL_SLOTS; }
}
