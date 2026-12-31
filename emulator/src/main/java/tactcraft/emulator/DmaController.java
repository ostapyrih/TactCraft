package tactcraft.emulator;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/**
 * The first DMA controller, an 8237A with its page registers: it carries bytes between memory and a card without the
 * processor. Only cards that really ask for bytes use it; the floppy controller of this machine does its own copying.
 */
final class DmaController {
    private static final int[] PAGE_PORTS = {0x87, 0x83, 0x81, 0x82};

    private static final class Channel {
        int baseAddress, baseCount, address, count, page, mode;
        boolean masked = true;
    }

    private final Memory memory;
    private final Channel[] channels = {new Channel(), new Channel(), new Channel(), new Channel()};
    private boolean high;
    private int finished;

    DmaController(Memory memory) {
        this.memory = memory;
    }

    static boolean owns(int port) { return port < 0x10 || port >= 0x81 && port <= 0x87 && channelOfPage(port) >= 0; }

    private static int channelOfPage(int port) {
        for (int i = 0; i < PAGE_PORTS.length; i++) {
            if (PAGE_PORTS[i] == port) {
                return i;
            }
        }
        return -1;
    }

    int read(int port) {
        if (port >= 0x80) {
            return channels[channelOfPage(port)].page;
        }
        if (port < 8) {
            Channel c = channels[port >> 1];
            int value = (port & 1) == 0 ? c.address : c.count;
            high = !high;
            return high ? value & 0xFF : value >> 8;
        }
        if (port == 8) {
            int status = finished;
            finished = 0;
            return status;
        }
        return 0xFF;
    }

    void write(int port, int value) {
        if (port >= 0x80) {
            channels[channelOfPage(port)].page = value;
            return;
        }
        if (port < 8) {
            Channel c = channels[port >> 1];
            boolean address = (port & 1) == 0;
            int old = address ? c.baseAddress : c.baseCount;
            int next = high ? old & 0xFF | value << 8 : old & 0xFF00 | value;
            high = !high;
            if (address) {
                c.baseAddress = c.address = next;
            } else {
                c.baseCount = c.count = next;
            }
            return;
        }
        switch (port) {
            case 0x0A -> channels[value & 3].masked = (value & 4) != 0;
            case 0x0B -> channels[value & 3].mode = value;
            case 0x0C -> high = false;
            case 0x0D -> reset();
            case 0x0E -> setMask(0);
            case 0x0F -> setMask(value);
            default -> { }
        }
    }

    private void setMask(int mask) {
        for (int i = 0; i < channels.length; i++) {
            channels[i].masked = (mask >> i & 1) != 0;
        }
    }

    void reset() {
        high = false;
        finished = 0;
        setMask(0xF);
    }

    /** Hands the next bytes of memory to a card. @return how many the channel had; fewer when it is masked or runs out */
    int toCard(int channel, byte[] target, int offset, int length) {
        Channel c = channels[channel];
        int done = 0;
        for (; done < length && !c.masked; done++) {
            target[offset + done] = (byte) memory.read8(c.page << 16 | c.address);
            c.address = (c.mode & 0x20) == 0 ? c.address + 1 & 0xFFFF : c.address - 1 & 0xFFFF;
            c.count = c.count - 1 & 0xFFFF;
            if (c.count == 0xFFFF) {
                finished |= 1 << channel;
                if ((c.mode & 0x10) != 0) {
                    c.address = c.baseAddress;
                    c.count = c.baseCount;
                } else {
                    c.masked = true;
                }
            }
        }
        return done;
    }

    void save(DataOutput out) throws IOException {
        for (Channel c : channels) {
            for (int value : new int[] {c.baseAddress, c.baseCount, c.address, c.count, c.page, c.mode}) {
                out.writeInt(value);
            }
            out.writeBoolean(c.masked);
        }
        out.writeBoolean(high);
        out.writeByte(finished);
    }

    void load(DataInput in) throws IOException {
        for (Channel c : channels) {
            c.baseAddress = in.readInt() & 0xFFFF;
            c.baseCount = in.readInt() & 0xFFFF;
            c.address = in.readInt() & 0xFFFF;
            c.count = in.readInt() & 0xFFFF;
            c.page = in.readInt() & 0xFF;
            c.mode = in.readInt() & 0xFF;
            c.masked = in.readBoolean();
        }
        high = in.readBoolean();
        finished = in.readUnsignedByte();
    }
}
