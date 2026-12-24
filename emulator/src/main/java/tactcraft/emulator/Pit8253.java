package tactcraft.emulator;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/**
 * Timer. Counts are computed from the machine clock when someone asks, so an idle timer is free.
 * Supports the modes PC software uses: 0 (one shot), 2 (rate) and 3 (square wave).
 */
final class Pit8253 {
    /** Input clock in Hz. This is also the unit of the machine clock. */
    static final int FREQUENCY = 1_193_182;

    private static final class Channel {
        int mode = 3, access = 3, reload = 0x10000;
        long started;
        int writeLow = -1, latched = -1;
        boolean readHigh;

        int count(long now) {
            long elapsed = now - started;
            if (mode == 0) {
                return (int) (reload - elapsed) & 0xFFFF;
            }
            int phase = (int) (elapsed % reload);
            return mode == 3 ? reload - phase * 2 % reload & 0xFFFE : reload - phase & 0xFFFF;
        }
    }

    private final Channel[] channels = {new Channel(), new Channel(), new Channel()};
    private long nextTick = Long.MAX_VALUE;

    void write(int index, int value, long now) {
        Channel c = channels[index];
        int reload;
        if (c.access == 1) {
            reload = value;
        } else if (c.access == 2) {
            reload = value << 8;
        } else if (c.writeLow < 0) {
            c.writeLow = value;
            return;
        } else {
            reload = c.writeLow | value << 8;
            c.writeLow = -1;
        }
        c.reload = reload == 0 ? 0x10000 : reload;
        c.started = now;
        if (index == 0) {
            nextTick = now + c.reload;
        }
    }

    void control(int value, long now) {
        int index = value >> 6;
        if (index == 3) {
            return;  // read-back exists only on the 8254
        }
        Channel c = channels[index];
        int access = (value >> 4) & 3;
        if (access == 0) {
            if (c.latched < 0) {
                c.latched = c.count(now);
            }
            return;
        }
        int mode = (value >> 1) & 7;
        c.mode = mode == 0 || mode == 1 || mode == 4 || mode == 5 ? 0 : 2 | mode & 1;
        c.access = access;
        c.writeLow = -1;
        c.latched = -1;
        c.readHigh = false;
        if (index == 0) {
            nextTick = Long.MAX_VALUE;  // stopped until a count is loaded
        }
    }

    int read(int index, long now) {
        Channel c = channels[index];
        int count = c.latched >= 0 ? c.latched : c.count(now);
        if (c.access != 3) {
            c.latched = -1;
            return c.access == 1 ? count & 0xFF : count >> 8;
        }
        int value = c.readHigh ? count >> 8 : count & 0xFF;
        if (c.readHigh) {
            c.latched = -1;
        }
        c.readHigh = !c.readHigh;
        return value;
    }

    /** Time of the next interrupt from channel 0. */
    long nextTick() { return nextTick; }

    /** Advances past a due interrupt. Ticks missed during a long stall are dropped, as on real hardware. */
    void tick(long now) {
        Channel c = channels[0];
        nextTick = c.mode == 0 ? Long.MAX_VALUE : nextTick + ((now - nextTick) / c.reload + 1) * c.reload;
    }

    void save(DataOutput out) throws IOException {
        for (Channel c : channels) {
            out.writeByte(c.mode);
            out.writeByte(c.access);
            out.writeInt(c.reload);
            out.writeLong(c.started);
            out.writeInt(c.writeLow);
            out.writeInt(c.latched);
            out.writeBoolean(c.readHigh);
        }
        out.writeLong(nextTick);
    }

    void load(DataInput in) throws IOException {
        for (Channel c : channels) {
            c.mode = in.readUnsignedByte();
            c.access = in.readUnsignedByte();
            c.reload = Math.max(1, in.readInt());
            c.started = in.readLong();
            c.writeLow = in.readInt();
            c.latched = in.readInt();
            c.readHigh = in.readBoolean();
        }
        nextTick = in.readLong();
    }

    double speakerHz() {
        return channels[2].mode == 3 ? (double) FREQUENCY / channels[2].reload : 0;
    }
}
