package tactcraft.emulator;

/**
 * A frame on an Ethernet cable, from the destination address to the last data byte.
 *
 * @param offset clocks of {@link Pit8253#FREQUENCY} since the start of the tick
 */
public record EthernetFrame(int offset, byte[] data) {
    /** The most that fits: two addresses, the type and 1500 bytes. */
    public static final int MAX_SIZE = 1514;
    /** Ten million bits per second. */
    public static final int BITS_PER_SECOND = 10_000_000;
    /** What each frame takes besides its data: preamble, checksum and the gap behind it, in bytes. */
    public static final int OVERHEAD = 24;
}
