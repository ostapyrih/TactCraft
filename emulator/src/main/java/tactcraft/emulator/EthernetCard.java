package tactcraft.emulator;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * An NE1000 or NE2000: a DP8390 network controller with 8 or 16 KB of its own memory and a chip with the address of
 * the card. The NE2000 moves two bytes at a time, so a program sees each byte of the address chip twice.
 *
 * <p>Registers: 0 to 0Fh belong to the controller, in pages; 10h to 17h are the window to the memory; reading 18h to
 * 1Fh resets the controller. The memory holds the frames to send and a ring for received ones, in pages of 256 bytes.
 */
final class EthernetCard implements Card {
    // Command register
    private static final int STOP = 1, START = 2, TRANSMIT = 4, REMOTE_READ = 1, REMOTE_WRITE = 2;
    // Interrupt status
    private static final int RECEIVED = 1, SENT = 2, SEND_ERROR = 8, OVERFLOW = 0x10, REMOTE_DONE = 0x40, IS_RESET = 0x80;
    // Receive configuration
    private static final int BROADCAST = 4, MULTICAST = 8, PROMISCUOUS = 0x10, MONITOR = 0x20;
    private static final int SENT_OK = 1, ABORTED = 8, NO_CARRIER = 0x10;
    /** Sixteen collisions with growing pauses between them, in bytes on the wire. */
    private static final int GIVING_UP = 10_000;
    private static final int WAITING = 64;

    private final IoPort port;
    private final byte[] prom = new byte[16];
    private final byte[] memory;

    private int command, interrupts, mask;
    private int start, stop, boundary, current;
    private int sendPage, sendCount, sendStatus;
    private int remoteAddress, remoteCount;
    /** Of a word that is just being read. */
    private int highByte;
    private int receiveConfig, sendConfig, dataConfig, receiveStatus, missed;
    private final byte[] address = new byte[6], multicast = new byte[8];
    private long sendDone = NEVER;

    /** Whether the cable is there and terminated. Anything else reflects each frame into itself. */
    private boolean cable;
    private final List<Outgoing> sent = new ArrayList<>();
    private final ArrayDeque<Outgoing> arriving = new ArrayDeque<>();

    private record Outgoing(long time, byte[] data) { }

    EthernetCard(IoPort port) {
        this.port = port;
        memory = new byte[port.isWide() ? 0x4000 : 0x2000];  // it begins at the address that equals its size
        prom[14] = prom[15] = 0x57;
        reset(0);
    }

    @Override
    public IoPort port() { return port; }

    void setAddress(byte[] mac) { System.arraycopy(mac, 0, prom, 0, 6); }

    void setCable(boolean works) { cable = works; }

    List<EthernetFrame> takeSent(long tickStart) {
        List<EthernetFrame> frames = sent.stream()
                .map(frame -> new EthernetFrame((int) Math.max(0, frame.time - tickStart), frame.data)).toList();
        sent.clear();
        return frames;
    }

    void receive(List<EthernetFrame> frames, long now) {
        for (EthernetFrame frame : frames) {
            if (arriving.size() < WAITING) {
                long last = arriving.isEmpty() ? 0 : arriving.getLast().time;
                arriving.add(new Outgoing(Math.max(last, now + frame.offset()), frame.data()));
            }
        }
    }

    private static long duration(int bytes) {
        return Math.max(1, (long) bytes * 8 * Pit8253.FREQUENCY / EthernetFrame.BITS_PER_SECOND);
    }

    @Override
    public boolean isInterrupting() { return (interrupts & mask & 0x7F) != 0; }

    @Override
    public long nextEvent() { return Math.min(sendDone, arriving.isEmpty() ? NEVER : arriving.peek().time); }

    @Override
    public void run(long now) {
        if (sendDone <= now) {
            sendDone = NEVER;
            command &= ~TRANSMIT;
            boolean loopback = (sendConfig & 6) != 0;
            sendStatus = loopback || cable ? SENT_OK : ABORTED | NO_CARRIER;
            interrupts |= loopback || cable ? SENT : SEND_ERROR;
        }
        while (!arriving.isEmpty() && arriving.peek().time <= now) {
            store(arriving.remove().data);
        }
    }

    // ---- Frames ----

    private void transmit(long now) {
        command |= TRANSMIT;
        if ((sendConfig & 6) != 0) {  // loopback
            sendDone = now + 1;
        } else if (cable) {
            byte[] frame = new byte[Math.min(sendCount, EthernetFrame.MAX_SIZE)];
            for (int i = 0; i < frame.length; i++) {
                frame[i] = (byte) peek((sendPage << 8) + i);
            }
            sent.add(new Outgoing(now, frame));
            sendDone = now + duration(frame.length + EthernetFrame.OVERHEAD);
        } else {
            sendDone = now + duration(GIVING_UP);
        }
    }

    private boolean wants(byte[] frame) {
        if ((receiveConfig & PROMISCUOUS) != 0) {
            return true;
        }
        if ((frame[0] & 1) == 0) {
            return Arrays.equals(frame, 0, 6, address, 0, 6);
        }
        boolean everybody = true;
        for (int i = 0; i < 6; i++) {
            everybody &= frame[i] == -1;
        }
        if (everybody) {
            return (receiveConfig & BROADCAST) != 0;
        }
        int hash = hash(frame);
        return (receiveConfig & MULTICAST) != 0 && (multicast[hash >> 3] >> (hash & 7) & 1) != 0;
    }

    /** The top six bits of the checksum over the address choose one of 64 filters. */
    private static int hash(byte[] frame) {
        int crc = -1;
        for (int i = 0; i < 6; i++) {
            for (int bit = 0; bit < 8; bit++) {
                boolean carry = (crc < 0) ^ (frame[i] >> bit & 1) != 0;
                crc = crc << 1 ^ (carry ? 0x04C11DB7 : 0);
            }
        }
        return crc >>> 26;
    }

    private void store(byte[] frame) {
        if ((command & STOP) != 0 || !cable || (sendConfig & 6) != 0 || (receiveConfig & MONITOR) != 0 || frame.length < 14
                || stop <= start || !wants(frame)) {
            return;
        }
        int count = frame.length + 4, pages = (count + 4 + 255) >> 8;
        int free = boundary > current ? boundary - current : stop - start - (current - boundary);
        if (current != boundary && pages >= free || current == boundary && pages >= stop - start) {
            interrupts |= OVERFLOW;
            missed = Math.min(missed + 1, 0xFF);
            return;
        }
        int next = current + pages;
        if (next >= stop) {
            next -= stop - start;
        }
        receiveStatus = 1 | ((frame[0] & 1) != 0 ? 0x20 : 0);
        int at = current << 8;
        for (int value : new int[] {receiveStatus, next, count & 0xFF, count >> 8}) {
            poke(at++, value);
        }
        for (byte b : frame) {
            poke(at, b);
            if (++at == stop << 8) {
                at = start << 8;
            }
        }
        current = next;
        interrupts |= RECEIVED;
    }

    // ---- Memory ----

    private int peek(int at) {
        at &= 0xFFFF;
        return at < memory.length ? prom[(port.isWide() ? at >> 1 : at) & 15] & 0xFF : at < memory.length * 2 ? memory[at - memory.length] & 0xFF : 0xFF;
    }

    private void poke(int at, int value) {
        at &= 0xFFFF;
        if (at >= memory.length && at < memory.length * 2) {
            memory[at - memory.length] = (byte) value;
        }
    }

    private int remoteOperation() { return command >> 3 & 7; }

    private void remoteStep() {
        remoteAddress = remoteAddress + 1 & 0xFFFF;
        if (remoteAddress == stop << 8 && remoteOperation() == REMOTE_READ) {
            remoteAddress = start << 8;
        }
        remoteCount = Math.max(0, remoteCount - 1);
        if (remoteCount == 0) {
            interrupts |= REMOTE_DONE;
        }
    }

    // ---- Registers ----

    @Override
    public int read(int register, long now) {
        if (register >= 0x18) {
            reset(now);
            return 0xFF;
        }
        if (register >= 0x10) {
            boolean words = port.isWide() && (dataConfig & 1) != 0;
            if (words && (register & 1) != 0) {
                return highByte;
            }
            if (remoteOperation() != REMOTE_READ || remoteCount == 0) {
                highByte = 0xFF;
                return 0xFF;
            }
            int value = peek(remoteAddress);
            remoteStep();
            if (words) {  // the chip fetches both, even when the processor wants only one
                highByte = peek(remoteAddress);
                remoteStep();
            }
            return value;
        }
        if (register == 0) {
            return command;
        }
        return switch (command >> 6) {
            case 0 -> switch (register) {
                case 3 -> boundary;
                case 4 -> sendStatus;
                case 7 -> interrupts;
                case 8 -> remoteAddress & 0xFF;
                case 9 -> remoteAddress >> 8;
                case 0x0C -> receiveStatus;
                case 0x0F -> {
                    int value = missed;
                    missed = 0;
                    yield value;
                }
                case 1, 2, 5, 6, 0x0D, 0x0E -> 0;
                default -> 0xFF;
            };
            case 1 -> register < 7 ? address[register - 1] & 0xFF : register == 7 ? current : multicast[register - 8] & 0xFF;
            case 2 -> switch (register) {
                case 1 -> start;
                case 2 -> stop;
                case 4 -> sendPage;
                case 0x0C -> receiveConfig | 0xC0;
                case 0x0D -> sendConfig | 0xE0;
                case 0x0E -> dataConfig | 0x80;
                case 0x0F -> mask | 0x80;
                default -> 0xFF;
            };
            default -> 0xFF;
        };
    }

    @Override
    public void write(int register, int value, long now) {
        if (register >= 0x18) {
            return;
        }
        if (register >= 0x10) {
            if (remoteOperation() == REMOTE_WRITE && remoteCount > 0) {
                poke(remoteAddress, value);
                remoteStep();
            }
            return;
        }
        if (register == 0) {
            command(value, now);
        } else if (command >> 6 == 0) {
            switch (register) {
                case 1 -> start = value;
                case 2 -> stop = value;
                case 3 -> boundary = value;
                case 4 -> sendPage = value;
                case 5 -> sendCount = sendCount & 0xFF00 | value;
                case 6 -> sendCount = sendCount & 0xFF | value << 8;
                case 7 -> interrupts &= ~(value & 0x7F);
                case 8 -> remoteAddress = remoteAddress & 0xFF00 | value;
                case 9 -> remoteAddress = remoteAddress & 0xFF | value << 8;
                case 0x0A -> remoteCount = remoteCount & 0xFF00 | value;
                case 0x0B -> remoteCount = remoteCount & 0xFF | value << 8;
                case 0x0C -> receiveConfig = value & 0x3F;
                case 0x0D -> sendConfig = value & 0x1F;
                case 0x0E -> dataConfig = value & 0x7F;
                default -> mask = value & 0x7F;
            }
        } else if (command >> 6 == 1) {
            if (register < 7) {
                address[register - 1] = (byte) value;
            } else if (register == 7) {
                current = value;
            } else {
                multicast[register - 8] = (byte) value;
            }
        }
    }

    private void command(int value, long now) {
        boolean sending = (command & TRANSMIT) != 0;
        command = value & ~TRANSMIT | (sending ? TRANSMIT : 0);
        if ((value & STOP) != 0) {
            interrupts |= IS_RESET;
            return;
        }
        if ((value & START) != 0) {
            interrupts &= ~IS_RESET;
        }
        if (remoteOperation() == REMOTE_READ && remoteCount == 0 || remoteOperation() == REMOTE_WRITE && remoteCount == 0) {
            interrupts |= REMOTE_DONE;
        }
        if ((value & TRANSMIT) != 0 && !sending) {
            transmit(now);
        }
    }

    @Override
    public void reset(long now) {
        command = STOP | 0x20;
        interrupts = IS_RESET;
        mask = 0;
        remoteCount = 0;
        sendDone = NEVER;
        arriving.clear();
    }

    // ---- Saving ----

    @Override
    public void save(DataOutput out) throws IOException {
        for (int value : new int[] {command, interrupts, mask, start, stop, boundary, current, sendPage, sendCount, sendStatus,
                remoteAddress, remoteCount, receiveConfig, sendConfig, dataConfig, receiveStatus, missed}) {
            out.writeShort(value);
        }
        out.write(address);
        out.write(multicast);
        out.write(memory);
        out.writeLong(sendDone);
    }

    @Override
    public void load(DataInput in) throws IOException {
        command = in.readUnsignedShort();
        interrupts = in.readUnsignedShort();
        mask = in.readUnsignedShort();
        start = in.readUnsignedShort();
        stop = in.readUnsignedShort();
        boundary = in.readUnsignedShort();
        current = in.readUnsignedShort();
        sendPage = in.readUnsignedShort();
        sendCount = in.readUnsignedShort();
        sendStatus = in.readUnsignedShort();
        remoteAddress = in.readUnsignedShort();
        remoteCount = in.readUnsignedShort();
        receiveConfig = in.readUnsignedShort();
        sendConfig = in.readUnsignedShort();
        dataConfig = in.readUnsignedShort();
        receiveStatus = in.readUnsignedShort();
        missed = in.readUnsignedShort();
        in.readFully(address);
        in.readFully(multicast);
        in.readFully(memory);
        sendDone = in.readLong();
        arriving.clear();
        sent.clear();
    }
}
