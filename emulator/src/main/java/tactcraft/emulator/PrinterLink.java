package tactcraft.emulator;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/** The socket and the buffer of a printer. The machine fills it on its worker thread, the host empties it. */
public final class PrinterLink implements ParallelDevice {
    /** Two kilobytes, as in the better printers of the time. */
    public static final int CAPACITY = 2048;

    private final ConcurrentLinkedQueue<Byte> buffer = new ConcurrentLinkedQueue<>();
    private final AtomicInteger size = new AtomicInteger();
    private volatile boolean on, paper;
    private boolean strobe;

    /** What the printer reports to the computer. */
    public void set(boolean on, boolean paper) {
        this.on = on;
        this.paper = paper;
    }

    @Override
    public void write(int data, int control, long now) {
        boolean pulse = (control & STROBE) != 0;
        if (pulse && !strobe && on && size.get() < CAPACITY) {
            buffer.add((byte) data);
            size.incrementAndGet();
        }
        strobe = pulse;
    }

    @Override
    public int status(long now) {
        if (!on) {
            return 0;  // all lines low: busy, not selected, error
        }
        return NO_ACK | SELECTED | (paper ? NO_ERROR : NO_PAPER) | (paper && size.get() < CAPACITY ? READY : 0);
    }

    /** The next character, or -1. */
    public int poll() {
        Byte next = buffer.poll();
        if (next == null) {
            return -1;
        }
        size.decrementAndGet();
        return next & 0xFF;
    }

    public boolean isEmpty() { return size.get() == 0; }

    public void clear() {
        while (poll() >= 0) {
            // thrown away
        }
    }

    public byte[] save() {
        Object[] waiting = buffer.toArray();
        byte[] bytes = new byte[waiting.length];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (Byte) waiting[i];
        }
        return bytes;
    }

    public void load(byte[] bytes) {
        clear();
        for (byte b : bytes) {
            buffer.add(b);
            size.incrementAndGet();
        }
    }
}
