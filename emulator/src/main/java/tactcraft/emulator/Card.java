package tactcraft.emulator;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/**
 * Something on the expansion bus: it answers at its own I/O addresses and may pull one interrupt line. Times
 * are in clocks of {@link Pit8253#FREQUENCY}. The machine asks for the next event after every access.
 */
interface Card {
    long NEVER = Long.MAX_VALUE;

    /** The addresses and the interrupt line it is set to. */
    IoPort port();

    int read(int register, long now);

    void write(int register, int value, long now);

    /** Level of the interrupt line. Cards that share a line are wired together. */
    default boolean isInterrupting() { return false; }

    default long nextEvent() { return NEVER; }

    /** Handles everything that is due. */
    default void run(long now) { }

    void reset(long now);

    void save(DataOutput out) throws IOException;

    void load(DataInput in) throws IOException;
}
