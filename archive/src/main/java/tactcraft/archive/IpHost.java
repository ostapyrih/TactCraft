package tactcraft.archive;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * A small computer on an Ethernet that answers PING and speaks TCP. It has a number instead of a whole address: in
 * network 3 it is 192.168.3.250, in network 1 it is 192.168.1.250, and in 10.3.7.0 it is 10.3.7.250, whatever others call their network. It answers to the
 * card that a packet came from, so it needs no router of its own.
 */
public final class IpHost {
    /** Somebody at the other end of a connection. */
    interface Peer {
        default void connected() { }

        default void received(byte[] data) { }

        /** Everything that was sent has arrived. */
        default void delivered() { }

        /** The other side sends no more. */
        default void finished() { }

        /** It is over, also when it broke. */
        default void closed() { }
    }

    interface Listener {
        /** Null refuses. */
        Peer accept(Connection connection);
    }

    public static final int FIRST_NUMBER = 250, LAST_NUMBER = 230;
    private static final int HEADER = 14, IP = 20, TCP = 20, SMALLEST_FRAME = 60, SEGMENT = 1460, WINDOW = 8192;
    private static final int FIN = 1, SYN = 2, RST = 4, PSH = 8, ACK = 16;
    private static final int SECOND = 20, PROBES = 3, MOST_CONNECTIONS = 32, TRIES = 7;

    private final byte[] card;
    private final Map<Integer, Listener> listeners = new HashMap<>();
    private final List<Connection> connections = new ArrayList<>();
    private List<byte[]> out = new ArrayList<>();
    private int number, probes, timer;

    /**
     * @param card six bytes
     * @param number the last one it had, or 0
     */
    public IpHost(byte[] card, int number) {
        this.card = card.clone();
        this.number = number < LAST_NUMBER || number > FIRST_NUMBER ? FIRST_NUMBER : number;
    }

    /** The last part of its address, or 0 while it looks for a free one. */
    public int number() { return probes >= PROBES ? number : 0; }

    /** For the next time. */
    public int saved() { return number; }

    /** As without power or a cable. */
    public void reset() {
        List.copyOf(connections).forEach(Connection::drop);
        connections.clear();
        out.clear();
        probes = 0;
        timer = 0;
    }

    void listen(int port, Listener listener) { listeners.put(port, listener); }

    void stop(int port) { listeners.remove(port); }

    boolean isFree(int port) { return !listeners.containsKey(port) && connections.stream().noneMatch(c -> c.localPort == port); }

    public List<byte[]> takeFrames() {
        List<byte[]> result = out;
        out = new ArrayList<>();
        return result;
    }

    /** Twenty times a second. */
    public void tick() {
        if (probes < PROBES) {
            if (--timer <= 0) {
                timer = SECOND / 2;
                if (++probes < PROBES) {
                    arp(1, new byte[] {-1, -1, -1, -1, -1, -1}, new byte[4], new byte[6], new byte[] {(byte) 192, (byte) 168, 1, (byte) number});
                }
            }
            return;
        }
        List.copyOf(connections).forEach(Connection::tick);
    }

    public void receive(byte[] frame) {
        if (frame.length < HEADER + IP || !(Arrays.equals(frame, 0, 6, card, 0, 6) || frame[0] == -1 && frame[5] == -1)) {
            return;
        }
        ByteBuffer in = ByteBuffer.wrap(frame);
        int type = in.getShort(12) & 0xFFFF;
        if (type == 0x0806 && frame.length >= HEADER + 28) {
            heardArp(frame, in);
        } else if (type == 0x0800 && probes >= PROBES) {
            packet(frame, in);
        }
    }

    // ---- Addresses ----

    private boolean isOurs(byte[] frame, int at) {
        return (frame[at] == (byte) 192 && frame[at + 1] == (byte) 168 || frame[at] == 10) && (frame[at + 3] & 0xFF) == number;
    }

    private void heardArp(byte[] frame, ByteBuffer in) {
        byte[] sender = Arrays.copyOfRange(frame, 22, 28);
        if (Arrays.equals(sender, card)) {
            return;
        }
        if (isOurs(frame, 28)) {  // somebody else has our number
            number = number <= LAST_NUMBER ? FIRST_NUMBER : number - 1;
            reset();
            return;
        }
        if (probes >= PROBES && in.getShort(20) == 1 && isOurs(frame, 38)) {
            arp(2, sender, Arrays.copyOfRange(frame, 38, 42), sender, Arrays.copyOfRange(frame, 28, 32));
        }
    }

    private void arp(int operation, byte[] to, byte[] from, byte[] target, byte[] wanted) {
        ByteBuffer frame = frame(to, 0x0806, SMALLEST_FRAME);
        frame.putShort((short) 1).putShort((short) 0x0800).put((byte) 6).put((byte) 4).putShort((short) operation);
        frame.put(card).put(from).put(target).put(wanted);
        out.add(frame.array());
    }

    private ByteBuffer frame(byte[] to, int type, int length) {
        return ByteBuffer.wrap(new byte[Math.max(length, SMALLEST_FRAME)]).put(to).put(card).putShort((short) type);
    }

    // ---- Packets ----

    private void packet(byte[] frame, ByteBuffer in) {
        int header = (frame[HEADER] & 15) * 4, length = in.getShort(16) & 0xFFFF;
        if ((frame[HEADER] & 0xF0) != 0x40 || header < IP || length < header || HEADER + length > frame.length || (in.getShort(20) & 0x3FFF) != 0
                || !isOurs(frame, 30) || sum(frame, HEADER, header, 0) != 0xFFFF) {
            return;
        }
        byte[] hardware = Arrays.copyOfRange(frame, 6, 12), from = Arrays.copyOfRange(frame, 26, 30), to = Arrays.copyOfRange(frame, 30, 34);
        byte[] data = Arrays.copyOfRange(frame, HEADER + header, HEADER + length);
        if (frame[23] == 1 && data.length >= 8 && data[0] == 8 && sum(data, 0, data.length, 0) == 0xFFFF) {
            data[0] = 0;
            data[2] = data[3] = 0;
            ByteBuffer.wrap(data).putShort(2, (short) ~sum(data, 0, data.length, 0));
            packet(hardware, to, from, 1, data);
        } else if (frame[23] == 6 && data.length >= TCP && sum(data, 0, data.length, pseudo(from, to, data.length)) == 0xFFFF) {
            segment(hardware, from, to, data);
        }
    }

    private void packet(byte[] hardware, byte[] from, byte[] to, int protocol, byte[] data) {
        ByteBuffer frame = frame(hardware, 0x0800, HEADER + IP + data.length);
        frame.put((byte) 0x45).put((byte) 0).putShort((short) (IP + data.length)).putInt(0).put((byte) 64).put((byte) protocol).putShort((short) 0)
                .put(from).put(to).put(data);
        frame.putShort(24, (short) ~sum(frame.array(), HEADER, IP, 0));
        out.add(frame.array());
    }

    private static int pseudo(byte[] from, byte[] to, int length) { return sum(to, 0, 4, sum(from, 0, 4, 6 + length)); }

    /** The sum of the internet, not turned around. */
    private static int sum(byte[] data, int from, int length, int start) {
        int sum = start;
        for (int i = 0; i < length; i++) {
            sum += (data[from + i] & 0xFF) << (i % 2 == 0 ? 8 : 0);
            sum = (sum & 0xFFFF) + (sum >> 16);
        }
        return sum;
    }

    // ---- Connections ----

    private void segment(byte[] hardware, byte[] from, byte[] to, byte[] data) {
        ByteBuffer in = ByteBuffer.wrap(data);
        int remotePort = in.getShort(0) & 0xFFFF, localPort = in.getShort(2) & 0xFFFF, flags = data[13];
        for (Connection c : connections) {
            if (c.localPort == localPort && c.remotePort == remotePort && Arrays.equals(c.remote, from) && Arrays.equals(c.local, to)) {
                c.hardware = hardware;
                c.receive(in, data, flags);
                return;
            }
        }
        if ((flags & RST) != 0) {
            return;
        }
        Listener listener = listeners.get(localPort);
        if ((flags & (SYN | ACK)) == SYN && listener != null && connections.size() < MOST_CONNECTIONS) {
            Connection c = new Connection(hardware, to, localPort, from, remotePort);
            c.peer = listener.accept(c);
            if (c.peer != null) {
                c.next = in.getInt(4) + 1;
                c.options(in, data);
                c.window = in.getShort(14) & 0xFFFF;
                connections.add(c);
                c.transmit(SYN | ACK, c.unacknowledged, null);
                return;
            }
        }
        // Nobody is here
        Connection nobody = new Connection(hardware, to, localPort, from, remotePort);
        nobody.next = in.getInt(4) + data.length - (data[12] >> 4 & 15) * 4 + ((flags & (SYN | FIN)) != 0 ? 1 : 0);
        nobody.transmit(RST | ACK, in.getInt(8), null);
    }

    /** One that we begin, to somebody whose card we know. */
    Connection connect(Connection known, int localPort, int remotePort, Peer peer) {
        Connection c = new Connection(known.hardware, known.local, localPort, known.remote, remotePort);
        c.peer = peer;
        c.begins = true;
        connections.add(c);
        c.transmit(SYN, c.unacknowledged, null);
        return c;
    }

    final class Connection {
        private byte[] hardware;
        final byte[] local, remote;
        final int localPort, remotePort;
        private Peer peer;
        private boolean begins, open, over;
        /** What we sent: the first byte that nobody has confirmed, and the one after the last. */
        private int unacknowledged = ThreadLocalRandom.current().nextInt(), sent = unacknowledged + 1;
        /** What we expect next. */
        private int next;
        private int window, segment = 536, quiet, tries, repeated, shut, linger;
        private byte[] data = new byte[0];
        /** The place of {@link #data} in the numbers of what we send. */
        private int start = unacknowledged + 1;
        private boolean closing, finished, told = true;

        private Connection(byte[] hardware, byte[] local, int localPort, byte[] remote, int remotePort) {
            this.hardware = hardware;
            this.local = local;
            this.localPort = localPort;
            this.remote = remote;
            this.remotePort = remotePort;
        }

        void send(byte[] more) {
            if (closing || over) {
                return;
            }
            int done = Math.clamp(unacknowledged - start, 0, data.length);
            byte[] all = Arrays.copyOfRange(data, done, data.length + more.length);
            System.arraycopy(more, 0, all, data.length - done, more.length);
            data = all;
            start += done;
            told = false;
            push();
        }

        /** After everything has gone. */
        void close() {
            closing = true;
            push();
        }

        void abort() {
            if (!over) {
                transmit(RST | ACK, sent, null);
                drop();
            }
        }

        private void drop() {
            if (!over) {
                over = true;
                connections.remove(this);
                peer.closed();
            }
        }

        private int end() { return start + data.length; }

        /** Sends what the other side has room for. */
        private void push() {
            if (!open || over) {
                return;
            }
            while (sent - end() < 0) {
                int size = Math.min(Math.min(segment, end() - sent), unacknowledged + window - sent);
                if (size <= 0) {
                    break;
                }
                transmit(ACK | PSH, sent, Arrays.copyOfRange(data, sent - start, sent - start + size));
                sent += size;
            }
            if (closing && sent == end()) {
                transmit(FIN | ACK, sent, null);
                sent++;
            }
        }

        private void tick() {
            if (sent == unacknowledged) {
                quiet = 0;
                if (closing && sent - end() > 0 && ++linger > 10 * SECOND) {  // it never says goodbye
                    drop();
                } else if (sent - end() < 0 && window == 0 && ++shut % SECOND == 0) {  // is there room now?
                    if (shut > 60 * SECOND) {
                        abort();
                        return;
                    }
                    transmit(ACK, sent, Arrays.copyOfRange(data, sent - start, sent - start + 1));
                    sent++;
                }
                return;
            }
            if (++quiet >= SECOND << Math.min(tries, 3)) {
                quiet = 0;
                if (++tries > TRIES) {
                    abort();
                } else {
                    again();
                }
            }
        }

        /** From the first thing that has not arrived. */
        private void again() {
            if (!open) {
                transmit(begins ? SYN : SYN | ACK, unacknowledged, null);
                return;
            }
            sent = unacknowledged;
            if (sent - end() > 0) {
                return;
            }
            if (window == 0 && sent != end()) {
                window = 1;
            }
            push();
        }

        private void options(ByteBuffer in, byte[] all) {
            int header = Math.min((all[12] >> 4 & 15) * 4, all.length);
            for (int i = TCP; i + 1 < header && all[i] != 0; i += all[i] == 1 ? 1 : Math.max(2, all[i + 1])) {
                if (all[i] == 2 && i + 4 <= header) {
                    segment = Math.clamp(in.getShort(i + 2) & 0xFFFF, 64, SEGMENT);
                }
            }
        }

        private void receive(ByteBuffer in, byte[] all, int flags) {
            int sequence = in.getInt(4), confirmed = in.getInt(8), header = (all[12] >> 4 & 15) * 4;
            if (header < TCP || header > all.length) {
                return;
            }
            if (!open && begins) {
                if ((flags & ACK) != 0 && confirmed != sent) {
                    return;
                }
                if ((flags & RST) != 0) {
                    drop();
                    return;
                }
                if ((flags & (SYN | ACK)) != (SYN | ACK)) {
                    return;
                }
                next = sequence + 1;
                options(in, all);
                opened(in, confirmed);
                transmit(ACK, sent, null);
                push();
                return;
            }
            if ((flags & RST) != 0) {
                if (sequence - next >= 0 && sequence - next < WINDOW) {
                    drop();
                }
                return;
            }
            if ((flags & SYN) != 0) {  // our answer got lost
                transmit(open ? ACK : SYN | ACK, open ? sent : unacknowledged, null);
                return;
            }
            if ((flags & ACK) == 0) {
                return;
            }
            if (!open) {
                if (confirmed != sent) {
                    return;
                }
                opened(in, confirmed);
            }
            confirm(in, confirmed, all.length == header);
            byte[] fresh = Arrays.copyOfRange(all, header, all.length);
            boolean last = (flags & FIN) != 0;
            if (fresh.length > 0 || last) {
                int known = next - sequence;
                if (known >= 0 && known < fresh.length) {
                    byte[] rest = Arrays.copyOfRange(fresh, known, fresh.length);
                    next += rest.length;
                    peer.received(rest);
                }
                if (over) {
                    return;
                }
                if (last && !finished && sequence + fresh.length == next) {
                    finished = true;
                    next++;
                    peer.finished();
                }
                transmit(ACK, sent, null);
            }
            push();
            if (finished && closing && unacknowledged - end() > 0) {
                drop();
            }
        }

        private void opened(ByteBuffer in, int confirmed) {
            open = true;
            unacknowledged = confirmed;
            window = in.getShort(14) & 0xFFFF;
            quiet = tries = 0;
            peer.connected();
        }

        private void confirm(ByteBuffer in, int confirmed, boolean bare) {
            if (confirmed - unacknowledged > 0 && confirmed - (end() + 1) <= 0) {
                unacknowledged = confirmed;
                if (sent - confirmed < 0) {
                    sent = confirmed;
                }
                quiet = tries = repeated = shut = 0;
            } else if (bare && confirmed == unacknowledged && sent != unacknowledged && ++repeated == 3) {
                window = in.getShort(14) & 0xFFFF;
                again();  // one got lost, the others after it have arrived for nothing
                return;
            }
            window = in.getShort(14) & 0xFFFF;
            if (!told && unacknowledged - end() >= 0) {
                told = true;
                peer.delivered();
            }
        }

        private void transmit(int flags, int sequence, byte[] content) {
            boolean first = (flags & SYN) != 0;
            byte[] all = new byte[TCP + (first ? 4 : 0) + (content == null ? 0 : content.length)];
            ByteBuffer to = ByteBuffer.wrap(all);
            to.putShort((short) localPort).putShort((short) remotePort).putInt(sequence).putInt((flags & ACK) != 0 ? next : 0)
                    .put((byte) (first ? 0x60 : 0x50)).put((byte) flags).putShort((short) WINDOW).putInt(0);
            if (first) {
                to.put((byte) 2).put((byte) 4).putShort((short) SEGMENT);
            }
            if (content != null) {
                to.put(content);
            }
            to.putShort(16, (short) ~sum(all, 0, all.length, pseudo(local, remote, all.length)));
            packet(hardware, local, remote, 6, all);
        }
    }
}
