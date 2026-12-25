package tactcraft.emulator;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * An RS-232 port with a 16550A. Until a program turns on its buffers of sixteen characters it is just an 8250A.
 * Characters take their real time on the line. A receiver with another speed or
 * format samples the bits at the wrong moments and gets garbage and framing errors, as in reality.
 */
final class SerialPort implements Card {
    /** Characters that can be on their way; more than any speed sends in several ticks. */
    private static final int LINE_CAPACITY = 4096;
    private static final int DATA_READY = 1, OVERRUN = 2, PARITY = 4, FRAMING = 8, BREAK = 0x10, THR_EMPTY = 0x20, IDLE = 0x40;
    private static final int OUT2 = 8, LOOP = 0x10;

    private static final int FIFO = 16;
    private static final int[] TRIGGERS = {1, 4, 8, 14};

    private final IoPort port;

    private int divisor = 12, interruptEnable, lineControl, modemControl, lineStatus = THR_EMPTY | IDLE, modemStatus, scratch;
    private int received, holding, shifting;
    /** The interrupt for an empty transmitter is remembered until it is read. */
    private boolean emptyPending;
    private long sent = NEVER;

    /** The FIFO control register: 0 while the buffers are off. */
    private int fifoControl;
    /** Characters with their errors above bit 8. */
    private final ArrayDeque<Integer> receiveFifo = new ArrayDeque<>(), sendFifo = new ArrayDeque<>();
    /** When too few characters have waited long enough to interrupt nevertheless. */
    private long timeout = NEVER;
    private boolean timedOut;

    /** @param errors what a character that has been sampled already suffered, or -1 */
    private record Arrival(long time, SerialEvent event, int errors) {
        Arrival(long time, SerialEvent event) {
            this(time, event, -1);
        }
    }

    private final ArrayDeque<Arrival> arriving = new ArrayDeque<>();
    private long lastArrival;
    private int lines, linesSent;
    private List<Arrival> departed = new ArrayList<>();

    SerialPort(IoPort port) {
        this.port = port;
    }

    @Override
    public IoPort port() { return port; }

    // ---- The line ----

    /** Takes what the other side sent during one of its ticks. */
    void receive(List<SerialEvent> events, long now) {
        for (SerialEvent event : events) {
            if (arriving.size() >= LINE_CAPACITY && event.kind() == SerialEvent.Kind.DATA) {
                continue;
            }
            long time = now + event.offset();
            if (event.kind() == SerialEvent.Kind.DATA) {
                time = Math.max(time, lastArrival + duration(event.divisor(), event.format()));
            }
            lastArrival = Math.max(time, lastArrival);
            arriving.add(new Arrival(lastArrival, event));
        }
    }

    /** What went out since the last call, with offsets from the given time. */
    List<SerialEvent> takeSent(long start) {
        if (departed.isEmpty()) {
            return List.of();
        }
        List<SerialEvent> events = departed.stream().map(d -> new SerialEvent((int) Math.max(0, d.time - start),
                d.event.kind(), d.event.value(), d.event.divisor(), d.event.format())).toList();
        departed = new ArrayList<>();
        return events;
    }

    /** Tells a newly connected device how the output lines are. */
    void announceLines(long now) {
        departed.add(new Arrival(now, SerialEvent.lines(0, linesSent)));
    }

    private void updateOutputs(long now) {
        int out = isLooped() ? 0 : modemControl & 3 | ((lineControl & 0x40) != 0 ? SerialEvent.BREAK : 0);
        if (out != linesSent) {
            linesSent = out;
            departed.add(new Arrival(now, SerialEvent.lines(0, out)));
        }
        updateInputs();
    }

    private void updateInputs() {
        int m = modemControl;
        int in = isLooped() ? (m & 2) << 3 | (m & 1) << 5 | (m & 4) << 4 | (m & 8) << 4 : lines & 0xF0;
        int changed = (in ^ modemStatus) >> 4;
        int delta = changed & 0xB;
        if ((changed & 4) != 0 && (in & SerialEvent.RI) == 0) {
            delta |= 4;  // only the end of a ring counts
        }
        modemStatus = in | modemStatus & 0xF | delta;
    }

    private boolean isLooped() { return (modemControl & LOOP) != 0; }

    // ---- Time ----

    private static int halfBits(int format) {
        int data = 5 + (format & 3);
        int stop = (format & 4) == 0 ? 2 : data == 5 ? 3 : 4;
        return 2 * (1 + data + ((format & 8) != 0 ? 1 : 0)) + stop;
    }

    /** Clocks that a character takes on the line. The 8250 runs from a 1.8432 MHz crystal, 16 cycles per bit. */
    static long duration(int divisor, int format) {
        return Math.max(1, (long) halfBits(format) * divisor * 8 * Pit8253.FREQUENCY / 1_843_200);
    }

    private int format() { return lineControl & 0x3F; }

    @Override
    public long nextEvent() {
        return Math.min(Math.min(sent, timeout), arriving.isEmpty() ? NEVER : arriving.peek().time);
    }

    @Override
    public void run(long now) {
        while (nextEvent() <= now) {
            if (timeout <= Math.min(sent, arriving.isEmpty() ? NEVER : arriving.peek().time)) {
                timeout = NEVER;
                timedOut = true;
            } else if (arriving.isEmpty() || sent <= arriving.peek().time) {
                finishSending();
            } else {
                arrive(arriving.remove());
            }
        }
    }

    private void finishSending() {
        long now = sent;
        SerialEvent event = SerialEvent.data(0, shifting, divisor, format());
        if (isLooped()) {
            accept(shifting, 0, now);
        } else {
            departed.add(new Arrival(now, event));
        }
        if (!sendFifo.isEmpty()) {
            holding = sendFifo.remove();
            startSending(now);
        } else if ((lineStatus & THR_EMPTY) == 0) {
            startSending(now);
        } else {
            sent = NEVER;
            lineStatus |= IDLE;
        }
    }

    private void startSending(long now) {
        shifting = holding & 0xFF >> 3 - (lineControl & 3);
        sent = now + duration(divisor, format());
        lineStatus &= ~IDLE;
        if (sendFifo.isEmpty()) {
            lineStatus |= THR_EMPTY;
            emptyPending = true;
        }
    }

    private void arrive(Arrival arrival) {
        SerialEvent event = arrival.event;
        if (event.kind() == SerialEvent.Kind.LINES) {
            boolean breaks = (event.value() & ~lines & SerialEvent.BREAK) != 0;
            lines = event.value();
            updateInputs();
            if (breaks && !isLooped()) {
                accept(0, BREAK | FRAMING, arrival.time);
            }
        } else if (!isLooped()) {
            if (arrival.errors >= 0) {
                accept(event.value(), arrival.errors, arrival.time);
            } else if (event.divisor() == divisor && event.format() == format()) {
                accept(event.value(), 0, arrival.time);
            } else {
                sample(event, arrival.time);
            }
        }
    }

    /** Reads the wave of a character with the timing of this port. */
    private void sample(SerialEvent event, long now) {
        List<Arrival> seen = new ArrayList<>();
        double bit = (double) divisor / event.divisor();  // in bits of the sender
        int data = 5 + (lineControl & 3);
        double end = halfBits(event.format()) / 2.0;
        for (double start = 0; start < end; ) {
            int value = 0;
            for (int i = 0; i < data; i++) {
                value |= level(event, start + (1.5 + i) * bit) << i;
            }
            double next = 1.5 + data;
            int errors = 0;
            if ((lineControl & 8) != 0) {
                errors = level(event, start + next * bit) == parity(value, lineControl) ? 0 : PARITY;
                next++;
            }
            boolean stop = level(event, start + next * bit) == 1;
            seen.add(new Arrival(now + seen.size() * duration(divisor, format()),
                    SerialEvent.data(0, value, divisor, format()), errors | (stop ? 0 : FRAMING)));
            start += next * bit;
            // The next character begins where the line falls again.
            while (start < end && level(event, start) == 0) {
                start = Math.floor(start) + 1;
            }
            while (start < end && level(event, start) == 1) {
                start = Math.floor(start) + 1;
            }
        }
        seen.reversed().forEach(arriving::addFirst);
    }

    /** The line at a time in bits since the character began. */
    private static int level(SerialEvent event, double time) {
        int bit = (int) time, data = 5 + (event.format() & 3);
        return bit == 0 ? 0 : bit <= data ? event.value() >> bit - 1 & 1
                : bit == data + 1 && (event.format() & 8) != 0 ? parity(event.value(), event.format()) : 1;
    }

    private static int parity(int value, int format) {
        boolean even = (format & 0x10) != 0;
        if ((format & 0x20) != 0) {
            return even ? 0 : 1;
        }
        return Integer.bitCount(value) & 1 ^ (even ? 0 : 1);
    }

    private boolean hasFifo() { return (fifoControl & 1) != 0; }

    private void accept(int value, int errors, long now) {
        if (hasFifo()) {
            if (receiveFifo.size() == FIFO) {
                lineStatus |= OVERRUN;
                return;
            }
            receiveFifo.add(value | errors << 8);
            if (receiveFifo.size() == 1) {
                lineStatus |= DATA_READY | errors;
            }
            waitForMore(now);
            return;
        }
        if ((lineStatus & DATA_READY) != 0) {
            errors |= OVERRUN;
        }
        received = value;
        lineStatus |= DATA_READY | errors;
    }

    /** Four characters of silence, or of a program that does not read, end the wait for a fuller buffer. */
    private void waitForMore(long now) {
        timedOut = false;
        timeout = receiveFifo.isEmpty() ? NEVER : now + 4 * duration(divisor, format());
    }

    private int readFifo(long now) {
        if (receiveFifo.isEmpty()) {
            return received;
        }
        received = receiveFifo.remove() & 0xFF;
        lineStatus = receiveFifo.isEmpty() ? lineStatus & ~DATA_READY : lineStatus | receiveFifo.peek() >> 8;
        waitForMore(now);
        return received;
    }

    private void controlFifo(int value) {
        boolean switched = ((value ^ fifoControl) & 1) != 0;
        if (switched || (value & 2) != 0) {
            receiveFifo.clear();
            lineStatus &= ~DATA_READY;
            timeout = NEVER;
            timedOut = false;
        }
        if ((switched || (value & 4) != 0) && !sendFifo.isEmpty()) {
            sendFifo.clear();
            lineStatus |= THR_EMPTY;
        }
        fifoControl = (value & 1) != 0 ? value & 0xC1 : 0;
    }

    // ---- Registers ----

    private int interruptSource() {
        if ((interruptEnable & 4) != 0 && (lineStatus & (OVERRUN | PARITY | FRAMING | BREAK)) != 0) {
            return 6;
        }
        if ((interruptEnable & 1) != 0 && (lineStatus & DATA_READY) != 0) {
            if (!hasFifo() || receiveFifo.size() >= TRIGGERS[fifoControl >> 6]) {
                return 4;
            }
            if (timedOut) {
                return 0xC;
            }
        }
        if ((interruptEnable & 2) != 0 && emptyPending) {
            return 2;
        }
        return (interruptEnable & 8) != 0 && (modemStatus & 0xF) != 0 ? 0 : 1;
    }

    /** On PC cards OUT2 connects the chip to the bus. */
    @Override
    public boolean isInterrupting() { return (modemControl & (OUT2 | LOOP)) == OUT2 && interruptSource() != 1; }

    private boolean isDivisorSelected() { return (lineControl & 0x80) != 0; }

    @Override
    public int read(int register, long now) {
        switch (register) {
            case 0:
                if (isDivisorSelected()) {
                    return divisor & 0xFF;
                }
                if (hasFifo()) {
                    return readFifo(now);
                }
                lineStatus &= ~DATA_READY;
                return received;
            case 1:
                return isDivisorSelected() ? divisor >> 8 & 0xFF : interruptEnable;
            case 2:
                int source = interruptSource();
                if (source == 2) {
                    emptyPending = false;
                }
                return source | (hasFifo() ? 0xC0 : 0);
            case 3:
                return lineControl;
            case 4:
                return modemControl;
            case 5:
                int status = lineStatus;
                lineStatus &= ~(OVERRUN | PARITY | FRAMING | BREAK);
                return status;
            case 6:
                int modem = modemStatus;
                modemStatus &= 0xF0;
                return modem;
            default:
                return scratch;
        }
    }

    @Override
    public void write(int register, int value, long now) {
        switch (register) {
            case 0 -> {
                if (isDivisorSelected()) {
                    setDivisor(divisor & 0xFF00 | value);
                    return;
                }
                emptyPending = false;
                if (sent == NEVER) {
                    holding = value;
                    startSending(now);
                } else if (hasFifo()) {
                    if (sendFifo.size() < FIFO) {
                        sendFifo.add(value);
                    }
                    lineStatus &= ~THR_EMPTY;
                } else {
                    holding = value;
                    lineStatus &= ~THR_EMPTY;
                }
            }
            case 1 -> {
                if (isDivisorSelected()) {
                    setDivisor(divisor & 0xFF | value << 8);
                    return;
                }
                if ((value & ~interruptEnable & 2) != 0 && (lineStatus & THR_EMPTY) != 0) {
                    emptyPending = true;
                }
                interruptEnable = value & 0xF;
            }
            case 2 -> controlFifo(value);
            case 3 -> {
                lineControl = value;
                updateOutputs(now);
            }
            case 4 -> {
                modemControl = value & 0x1F;
                updateOutputs(now);
            }
            case 7 -> scratch = value;
            default -> { }
        }
    }

    private void setDivisor(int value) {
        divisor = value == 0 ? 0x10000 : value;
    }

    @Override
    public void reset(long now) {
        interruptEnable = lineControl = modemControl = 0;
        lineStatus = THR_EMPTY | IDLE;
        modemStatus &= 0xF0;
        emptyPending = false;
        sent = NEVER;
        controlFifo(0);
        updateOutputs(now);
    }

    @Override
    public void save(DataOutput out) throws IOException {
        for (int value : new int[] {divisor, interruptEnable, lineControl, modemControl, lineStatus, modemStatus, scratch | fifoControl << 8,
                received, holding, shifting, lines, linesSent, arriving.size()}) {
            out.writeInt(value);
        }
        out.writeBoolean(emptyPending);
        out.writeLong(sent);
        out.writeLong(lastArrival);
        for (Arrival a : arriving) {
            out.writeLong(a.time);
            out.writeBoolean(a.event.kind() == SerialEvent.Kind.DATA);
            out.writeInt(a.event.value());
            out.writeInt(a.event.divisor());
            out.writeByte(a.event.format());
            out.writeByte(a.errors);
        }
        if (hasFifo()) {
            for (ArrayDeque<Integer> fifo : List.of(receiveFifo, sendFifo)) {
                out.writeByte(fifo.size());
                for (int c : fifo) {
                    out.writeShort(c);
                }
            }
            out.writeLong(timeout);
            out.writeBoolean(timedOut);
        }
    }

    @Override
    public void load(DataInput in) throws IOException {
        divisor = in.readInt();
        interruptEnable = in.readInt();
        lineControl = in.readInt();
        modemControl = in.readInt();
        lineStatus = in.readInt();
        modemStatus = in.readInt();
        int both = in.readInt();  // the buffers came later, and older states have none
        scratch = both & 0xFF;
        fifoControl = both >> 8;
        received = in.readInt();
        holding = in.readInt();
        shifting = in.readInt();
        lines = in.readInt();
        linesSent = in.readInt();
        int count = in.readInt();
        emptyPending = in.readBoolean();
        sent = in.readLong();
        lastArrival = in.readLong();
        arriving.clear();
        for (int i = 0; i < count; i++) {
            long time = in.readLong();
            SerialEvent.Kind kind = in.readBoolean() ? SerialEvent.Kind.DATA : SerialEvent.Kind.LINES;
            arriving.add(new Arrival(time, new SerialEvent(0, kind, in.readInt(), in.readInt(), in.readUnsignedByte()), in.readByte()));
        }
        receiveFifo.clear();
        sendFifo.clear();
        timeout = NEVER;
        timedOut = false;
        if (hasFifo()) {
            for (ArrayDeque<Integer> fifo : List.of(receiveFifo, sendFifo)) {
                for (int size = in.readUnsignedByte(); size > 0; size--) {
                    fifo.add(in.readUnsignedShort());
                }
            }
            timeout = in.readLong();
            timedOut = in.readBoolean();
        }
    }
}
