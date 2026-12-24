package tactcraft.emulator;

/**
 * What is plugged into a printer port. It runs together with the machine, because programs wait for its answer
 * to every character. Times are in clocks of {@link Pit8253#FREQUENCY}.
 */
public interface ParallelDevice {
    /** Lines of the control register, as the program writes them. */
    int STROBE = 1, AUTO_FEED = 2, INIT = 4, SELECT_IN = 8;
    /** Lines of the status register, as the program reads them. */
    int NO_ERROR = 8, SELECTED = 0x10, NO_PAPER = 0x20, NO_ACK = 0x40, READY = 0x80;

    /** An empty socket: all inputs float high, and the one for "busy" is inverted. */
    ParallelDevice NOTHING = new ParallelDevice() {
        @Override public void write(int data, int control, long now) { }
        @Override public int status(long now) { return NO_ERROR | SELECTED | NO_PAPER | NO_ACK; }
    };

    /** The program changed an output. */
    void write(int data, int control, long now);

    int status(long now);
}
