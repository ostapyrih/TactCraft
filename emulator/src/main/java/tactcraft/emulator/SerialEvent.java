package tactcraft.emulator;

/**
 * Something that happens on a serial line. Senders and receivers live in different simulated times, so events
 * carry their offset within a game tick and keep their distances on the other side.
 *
 * @param offset clocks of {@link Pit8253#FREQUENCY} since the start of the tick
 * @param kind what happened
 * @param value the character for DATA, otherwise the lines that are on now
 * @param divisor speed as 115200 / baud, for DATA
 * @param format bits 0 to 5 of the line control register of an 8250: length, stop bits and parity, for DATA
 */
public record SerialEvent(int offset, Kind kind, int value, int divisor, int format) {
    public enum Kind { DATA, LINES }

    /** What a computer drives. */
    public static final int DTR = 1, RTS = 2;
    /** What a computer sees, as in the modem status register. */
    public static final int CTS = 0x10, DSR = 0x20, RI = 0x40, DCD = 0x80;
    /** The data line itself is held, in both directions. */
    public static final int BREAK = 0x100;
    public static final int FORMAT_8N1 = 3;

    public static SerialEvent lines(int offset, int lines) { return new SerialEvent(offset, Kind.LINES, lines, 0, 0); }

    public static SerialEvent data(int offset, int value, int divisor, int format) {
        return new SerialEvent(offset, Kind.DATA, value, divisor, format);
    }

    /** What the computer at the other end of a null modem cable sees. */
    public SerialEvent crossed() {
        if (kind == Kind.DATA) {
            return this;
        }
        return lines(offset, ((value & DTR) != 0 ? DSR | DCD : 0) | ((value & RTS) != 0 ? CTS : 0) | value & BREAK);
    }
}
