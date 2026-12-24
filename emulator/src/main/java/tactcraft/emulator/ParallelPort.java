package tactcraft.emulator;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/** A printer port: eight data lines, four outputs for control and five inputs for status. */
final class ParallelPort implements Card {
    private final IoPort port;
    private ParallelDevice device = ParallelDevice.NOTHING;
    private int data, control;

    ParallelPort(IoPort port) {
        this.port = port;
    }

    @Override
    public IoPort port() { return port; }

    void connect(ParallelDevice device, long now) {
        this.device = device;
        device.write(data, control, now);
    }

    /** What the data lines carry now. */
    int data() { return data; }

    @Override
    public int read(int register, long now) {
        return switch (register) {
            case 0 -> data;
            case 1 -> device.status(now) & 0xF8 | 7;
            default -> control | 0xE0;
        };
    }

    @Override
    public void write(int register, int value, long now) {
        if (register == 1) {
            return;
        }
        if (register == 0) {
            data = value;
        } else {
            control = value & 0x1F;
        }
        device.write(data, control, now);
    }

    @Override
    public void reset(long now) {
        data = control = 0;
        device.write(data, control, now);
    }

    @Override
    public void save(DataOutput out) throws IOException {
        out.writeByte(data);
        out.writeByte(control);
    }

    @Override
    public void load(DataInput in) throws IOException {
        data = in.readUnsignedByte();
        control = in.readUnsignedByte();
    }
}
