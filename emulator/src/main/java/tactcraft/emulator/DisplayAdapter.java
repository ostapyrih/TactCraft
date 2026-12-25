package tactcraft.emulator;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/** A video card in its slot. */
interface DisplayAdapter {
    int read(int port, long now);

    void write(int port, int value);

    /** What the monitor shows right now. */
    ScreenFrame frame(Memory mem);

    void save(DataOutput out) throws IOException;

    void load(DataInput in) throws IOException;
}
