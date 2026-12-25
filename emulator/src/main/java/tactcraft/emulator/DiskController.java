package tactcraft.emulator;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * TactCraft's own disk controller, used only by TactBIOS. Programs reach disks through INT 13h;
 * those that drive the NEC 765 or a hard disk controller directly will not find one.
 *
 * <p>Ports, relative to {@link #BASE}: 0 drive, 1 status, 2 command, 3 sector count,
 * 4-6 first sector, 7 drive type, 8-A memory address, C-D cylinders, E heads, F sectors per track.
 * Status is an INT 13h error code, or 0xFF while busy. IRQ 6 marks the end of a transfer.
 */
final class DiskController {
    static final int BASE = 0x2C0;
    static final int IRQ = 6;
    private static final int BUSY = 0xFF;
    private static final int OK = 0, BAD_COMMAND = 1, WRITE_PROTECTED = 3, SECTOR_NOT_FOUND = 4, CHANGED = 6,
            CONTROLLER_FAILURE = 0x20, NOT_READY = 0x80;
    private static final int HARD_DISK_TYPE = 0x80;

    /** As the IBM BIOS does: the motor keeps turning for two seconds after the last access. */
    private static final long MOTOR_OFF_DELAY = 2L * Pit8253.FREQUENCY;
    /** Nobody listens for longer than a tick; this only keeps the list small if nobody listens at all. */
    private static final int MAX_MOVES = 64;

    /** One drive and what the mechanism is doing. */
    static final class Drive {
        final FloppyType type;  // null for a hard disk
        Disk disk;
        boolean changed;
        private int cylinder;
        private int nextSector = -1;
        /** When the motor stops. Not saved: a machine that wakes up starts with its motors off. */
        private long motorUntil = Long.MIN_VALUE;

        Drive(FloppyType type, Disk disk) {
            this.type = type;
            this.disk = disk;
        }

        void stopMotor() { motorUntil = Long.MIN_VALUE; }

        /** The medium, or null when there is none or this drive cannot read it. */
        private Disk readable() {
            if (disk == null || type == null) {
                return disk;
            }
            FloppyType format = FloppyType.of(disk.geometry());
            return format != null && type.reads(format) ? disk : null;
        }

        /** Cylinders between the heads and a sector. */
        private int distance(int sector) {
            DiskGeometry g = disk.geometry();
            return Math.abs(sector / (g.heads() * g.sectors()) - cylinder);
        }

        /** Seconds needed to reach the first sector and transfer all of them. */
        private double access(int first, int count) {
            if (type == FloppyType.CARD) {
                nextSector = first + count;
                return count / 2000.0;
            }
            DiskGeometry g = disk.geometry();
            int distance = distance(first);
            boolean floppy = type != null;
            double revolution = floppy ? 1 / 5.0 : 1 / 60.0;
            double seconds = 0;
            if (distance > 0) {
                seconds += floppy ? 0.015 + 0.006 * distance : 0.003 + 0.0002 * distance;
            }
            if (first != nextSector) {
                seconds += revolution / 2;
            }
            int interleave = floppy ? 1 : 3;
            seconds += count * revolution * interleave / g.sectors();
            cylinder = (first + count - 1) / (g.heads() * g.sectors());
            nextSector = first + count;
            return seconds;
        }
    }

    private final Memory mem;
    private final Drive[] floppies;
    private final Drive[] hardDisks;
    private final byte[] buffer = new byte[DiskGeometry.SECTOR_SIZE];
    private final int[] registers = new int[16];
    private int result;
    private long finished = Long.MAX_VALUE;
    private boolean hardDiskUsed;

    /** A head movement and the time it began. */
    record Move(boolean hardDisk, int drive, int cylinders, long time) { }

    private final List<Move> moves = new ArrayList<>();

    DiskController(Memory mem, Drive[] floppies, Drive[] hardDisks) {
        this.mem = mem;
        this.floppies = floppies;
        this.hardDisks = hardDisks;
    }

    /** Time at which the running transfer ends. */
    long finished() { return finished; }

    void finish() { finished = Long.MAX_VALUE; }

    boolean isBusy() { return finished != Long.MAX_VALUE; }

    /** Bit n is set while floppy drive n turns. */
    int floppyMotors(long now) {
        int motors = 0;
        for (int i = 0; i < floppies.length; i++) {
            if (now < floppies[i].motorUntil) {
                motors |= 1 << i;
            }
        }
        return motors;
    }

    /** Whether a hard disk worked since the last call. */
    boolean takeHardDiskUsed() {
        boolean used = hardDiskUsed;
        hardDiskUsed = isBusy() && registers[0] >= 0x80;
        return used;
    }

    /** Head movements since the last call. */
    List<Move> takeMoves() {
        if (moves.isEmpty()) {
            return List.of();
        }
        List<Move> taken = List.copyOf(moves);
        moves.clear();
        return taken;
    }

    int read(int port) {
        return port == 1 ? (isBusy() ? BUSY : result) : registers[port];
    }

    void write(int port, int value, long now) {
        if (port != 2) {
            registers[port] = value;
            return;
        }
        if (isBusy()) {
            return;
        }
        Drive drive = selected();
        if (value == 3) {
            describe(drive);
            result = OK;
        } else if (value == 6) {
            result = drive != null && drive.changed ? CHANGED : OK;
            if (drive != null) {
                drive.changed = false;
            }
        } else {
            result = transfer(drive, value, now);
        }
    }

    void save(DataOutput out) throws IOException {
        for (int value : registers) {
            out.writeByte(value);
        }
        out.writeByte(result);
        out.writeLong(finished);
        for (Drive[] set : new Drive[][] {floppies, hardDisks}) {
            for (Drive drive : set) {
                out.writeBoolean(drive.changed);
                out.writeInt(drive.cylinder);
                out.writeInt(drive.nextSector);
            }
        }
    }

    void load(DataInput in) throws IOException {
        for (int i = 0; i < registers.length; i++) {
            registers[i] = in.readUnsignedByte();
        }
        result = in.readUnsignedByte();
        finished = in.readLong();
        for (Drive[] set : new Drive[][] {floppies, hardDisks}) {
            for (Drive drive : set) {
                drive.changed = in.readBoolean();
                drive.cylinder = in.readInt();
                drive.nextSector = in.readInt();
            }
        }
    }

    private Drive selected() {
        int number = registers[0];
        Drive[] set = number < 0x80 ? floppies : hardDisks;
        int index = number & 0x7F;
        return index < set.length ? set[index] : null;
    }

    private void describe(Drive drive) {
        Disk disk = drive == null ? null : drive.readable();
        DiskGeometry g = disk == null ? new DiskGeometry(0, 0, 0) : disk.geometry();
        registers[7] = drive == null ? 0 : drive.type == null ? HARD_DISK_TYPE : drive.type.code;
        registers[12] = g.cylinders() & 0xFF;
        registers[13] = g.cylinders() >> 8;
        registers[14] = g.heads();
        registers[15] = g.sectors();
    }

    private int transfer(Drive drive, int command, long now) {
        Disk disk = drive == null ? null : drive.readable();
        if (drive != null && drive.type != null && !drive.type.isCard()) {
            drive.motorUntil = now + MOTOR_OFF_DELAY;  // it turns even without a floppy
        }
        if (disk == null) {
            return NOT_READY;
        }
        if (command != 1 && command != 2 && command != 4 && command != 5) {
            return BAD_COMMAND;
        }
        int first = registers[4] | registers[5] << 8 | registers[6] << 16;
        int count = registers[3];
        if (first + count > disk.geometry().totalSectors()) {
            return SECTOR_NOT_FOUND;
        }
        if ((command == 2 || command == 5) && disk.isReadOnly()) {
            return WRITE_PROTECTED;
        }
        int address = registers[8] | registers[9] << 8 | registers[10] << 16;
        try {
            for (int i = 0; i < count; i++, address += buffer.length) {
                switch (command) {
                    case 1 -> {
                        disk.read(first + i, buffer);
                        for (int b = 0; b < buffer.length; b++) {
                            mem.write8(address + b, buffer[b]);
                        }
                    }
                    case 2 -> {
                        for (int b = 0; b < buffer.length; b++) {
                            buffer[b] = (byte) mem.read8(address + b);
                        }
                        disk.write(first + i, buffer);
                    }
                    case 5 -> {
                        java.util.Arrays.fill(buffer, (byte) 0xF6);
                        disk.write(first + i, buffer);
                    }
                    default -> { }
                }
            }
        } catch (IOException e) {
            return CONTROLLER_FAILURE;
        }
        if (count > 0) {
            boolean hard = drive.type == null, card = drive.type == FloppyType.CARD;
            int distance = card ? 0 : drive.distance(first);
            if (distance > 0 && moves.size() < MAX_MOVES) {
                moves.add(new Move(hard, registers[0] & 0x7F, distance, now));
            }
            finished = now + (long) (drive.access(first, count) * Pit8253.FREQUENCY);
            if (hard) {
                hardDiskUsed = true;
            } else if (!card) {
                drive.motorUntil = finished + MOTOR_OFF_DELAY;
            }
        }
        return OK;
    }
}
