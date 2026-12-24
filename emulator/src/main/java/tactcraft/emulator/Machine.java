package tactcraft.emulator;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.List;
import java.util.function.Supplier;

/**
 * An XT-class computer. Call {@link #runTick()} once per game tick: it simulates 1/20 s and never
 * more than the configured number of instructions. A machine that waits costs next to nothing.
 *
 * <p>Not thread-safe. The host must hand over keys and disks on the thread that runs the machine.
 */
public final class Machine {
    public static final int TICKS_PER_SECOND = 20;
    /** Speed of a 4.77 MHz 8088, roughly. */
    public static final int XT_SPEED = 330_000;
    private static final int KEYBOARD_BUFFER = 64;

    /**
     * @param instructionsPerSecond CPU speed
     * @param ramKib a multiple of 64, at most 640
     * @param floppyDrives up to two
     * @param hardDisks up to two
     * @param cmos 128 bytes of battery-backed settings, written by the machine
     * @param clock wall clock the guest sees until it sets its own time
     */
    public record Config(int instructionsPerSecond, int ramKib, List<FloppyType> floppyDrives, List<Disk> hardDisks,
                         byte[] cmos, Supplier<LocalDateTime> clock) {
        public Config {
            if (instructionsPerSecond < 1000 || ramKib < 64 || ramKib > 640 || ramKib % 64 != 0
                    || floppyDrives.size() > 2 || hardDisks.size() > 2 || cmos.length != 128) {
                throw new IllegalArgumentException("unsupported configuration");
            }
            floppyDrives = List.copyOf(floppyDrives);
            hardDisks = List.copyOf(hardDisks);
        }
    }

    private final int speed;
    private final Memory mem = new Memory();
    private final Pic8259 pic = new Pic8259();
    private final Pit8253 pit = new Pit8253();
    private final Cga cga = new Cga();
    private final Cmos cmos;
    private final DiskController disks;
    private final DiskController.Drive[] floppies;
    private final Cpu8086 cpu;

    private final ArrayDeque<Integer> keys = new ArrayDeque<>();
    private int scanCode;
    private boolean scanCodeWaiting;
    private int systemControl;  // port 61

    /** Time in instruction slots, including those skipped while halted. */
    private long slots;

    public Machine(Config config) {
        speed = config.instructionsPerSecond();
        mem.mapRam(0, config.ramKib() * 1024);
        mem.mapRam(Cga.MEMORY, Cga.MEMORY_SIZE);
        mem.load(0xF0000, loadBios());
        cmos = new Cmos(config.clock(), config.cmos());
        floppies = config.floppyDrives().stream()
                .map(type -> new DiskController.Drive(type, null)).toArray(DiskController.Drive[]::new);
        disks = new DiskController(mem, floppies, config.hardDisks().stream()
                .map(disk -> new DiskController.Drive(null, disk)).toArray(DiskController.Drive[]::new));
        cpu = new Cpu8086(mem, new Ports(), this::acknowledge);
    }

    private static byte[] loadBios() {
        try (InputStream in = Machine.class.getResourceAsStream("bios.bin")) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ---- Host interface ----

    /**
     * Simulates one game tick.
     *
     * @return instructions actually executed, a measure of the host time used
     */
    public int runTick() {
        long end = slots + speed / TICKS_PER_SECOND;
        int executed = 0;
        while (slots < end) {
            long now = clock();
            fireEvents(now);
            long wait = Math.min(pit.nextTick(), disks.finished()) - now;
            // Slots until the next event, rounded up; the division cannot overflow for sane waits.
            long limit = end - slots;
            if (wait < Pit8253.FREQUENCY) {
                limit = Math.min(limit, Math.max(1, (wait * speed + Pit8253.FREQUENCY - 1) / Pit8253.FREQUENCY));
            }
            int done = cpu.run((int) limit);
            executed += done;
            slots += cpu.isHalted() ? limit : done;
        }
        return executed;
    }

    /** Queues a key event as an XT scan code; releases have bit 7 set. Dropped when the queue is full. */
    public void key(int code) {
        if (keys.size() < KEYBOARD_BUFFER) {
            keys.add(code);
            nextKey();
        }
    }

    /** Puts a floppy in a drive, or takes it out when null. Returns what was there before. */
    public Disk insertFloppy(int drive, Disk floppy) {
        Disk previous = floppies[drive].disk;
        floppies[drive].disk = floppy;
        floppies[drive].changed = true;
        return previous;
    }

    public Cga video() { return cga; }

    /** A copy of the 16 KiB of video memory. */
    public byte[] videoMemory() { return mem.dump(Cga.MEMORY, Cga.MEMORY_SIZE); }

    /** Pitch of the PC speaker, or 0 when it is silent. */
    public double speakerHz() { return (systemControl & 3) == 3 ? pit.speakerHz() : 0; }

    public boolean isDiskBusy() { return disks.isBusy(); }

    // ---- Internals ----

    /** Current time in timer clocks. */
    private long clock() {
        long s = slots + cpu.executedInRun();
        return s / speed * Pit8253.FREQUENCY + s % speed * Pit8253.FREQUENCY / speed;
    }

    private void fireEvents(long now) {
        if (pit.nextTick() <= now) {
            pit.tick(now);
            pic.request(0);
        }
        if (disks.finished() <= now) {
            disks.finish();
            pic.request(DiskController.IRQ);
        }
        updateInterruptLine();
    }

    private void updateInterruptLine() {
        cpu.setInterruptLine(pic.isInterrupting());
    }

    private int acknowledge() {
        int vector = pic.acknowledge();
        updateInterruptLine();
        return vector;
    }

    private void nextKey() {
        if (!scanCodeWaiting && !keys.isEmpty()) {
            scanCode = keys.remove();
            scanCodeWaiting = true;
            pic.request(1);
            updateInterruptLine();
        }
    }

    private final class Ports implements PortBus {
        @Override
        public int in8(int port) {
            port &= 0x3FF;  // the XT decodes ten address lines
            if (port >= DiskController.BASE && port < DiskController.BASE + 16) {
                return disks.read(port - DiskController.BASE);
            }
            return switch (port) {
                case 0x20 -> pic.readCommand();
                case 0x21 -> pic.readData();
                case 0x40, 0x41, 0x42 -> pit.read(port - 0x40, clock());
                case 0x60 -> scanCode;
                case 0x61 -> systemControl;
                case 0x71 -> cmos.read();
                case 0x3D5, 0x3DA -> cga.read(port, clock());
                default -> 0xFF;
            };
        }

        @Override
        public void out8(int port, int value) {
            port &= 0x3FF;
            if (port >= DiskController.BASE && port < DiskController.BASE + 16) {
                disks.write(port - DiskController.BASE, value, clock());
                cpu.stop();  // the next event may have moved
                return;
            }
            switch (port) {
                case 0x20 -> pic.writeCommand(value);
                case 0x21 -> pic.writeData(value);
                case 0x40, 0x41, 0x42 -> pit.write(port - 0x40, value, clock());
                case 0x43 -> pit.control(value, clock());
                case 0x61 -> {
                    if ((value & 0x80) != 0) {
                        scanCodeWaiting = false;
                    }
                    systemControl = value;
                    if ((value & 0x80) == 0) {
                        nextKey();
                    }
                }
                case 0x70 -> cmos.select(value);
                case 0x71 -> cmos.write(value);
                default -> cga.write(port, value);
            }
            if (port == 0x40 || port == 0x43) {
                cpu.stop();
            }
            if (port <= 0x21) {
                updateInterruptLine();
            }
        }
    }
}
