package tactcraft.emulator;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.Arrays;

/**
 * A streamer for quarter-inch cassettes at the SCSI card, for Novak NetWork.
 *
 * <p>Registers: 0 status (see the constants; a write forgets that the cassette was changed), 1 always 5Ah, 2-4 number of the
 * first block, 5 command (1 read, 2 write), 6 how many blocks, up to 32, 7 their data, one byte after another. Setting the
 * number of blocks begins with the first byte again, and so does the end of a command.
 *
 * <p>The tape has nine pairs of tracks, one there and the next one back, so any place is at most one run of the tape away.
 */
final class TapeDrive implements Card {
    private static final int PRESENT = 1, CHANGED = 2, FAILED = 8, BUSY = 16;
    private static final int READ = 1, WRITE = 2;
    private static final int MOST = 32, TRACKS = 18;
    /** 90 KB in a second, and 90 inches of tape when it only winds. */
    private static final double BLOCKS_PER_SECOND = 180, SECONDS_PER_TRACK = 80;

    private final byte[] buffer = new byte[MOST * DiskGeometry.SECTOR_SIZE];
    private Disk tape;
    private boolean changed = true, failed;
    /** Where the head is. */
    private int head;
    private int block, count = 1, position;
    private long busyUntil;

    @Override
    public IoPort port() { return IoPort.TAPE; }

    /** A cassette gets rewound when somebody puts it in. */
    Disk insert(Disk next) {
        Disk previous = tape;
        tape = next;
        changed = true;
        head = 0;
        busyUntil = 0;
        return previous;
    }

    /** How far a block is from the beginning of the tape, as a part of its length. */
    private double along(int number) {
        double tracks = (double) number * TRACKS / tape.geometry().totalSectors(), part = tracks % 1;
        return (int) tracks % 2 == 0 ? part : 1 - part;
    }

    @Override
    public int read(int register, long now) {
        return switch (register) {
            case 0 -> (tape != null ? PRESENT : 0) | (changed ? CHANGED : 0) | (failed ? FAILED : 0) | (now < busyUntil ? BUSY : 0);
            case 1 -> 0x5A;
            case 7 -> {
                int value = buffer[position] & 0xFF;
                position = (position + 1) % buffer.length;
                yield value;
            }
            default -> 0xFF;
        };
    }

    @Override
    public void write(int register, int value, long now) {
        switch (register) {
            case 0 -> changed = false;
            case 2, 3, 4 -> {
                int shift = 8 * (register - 2);
                block = block & ~(0xFF << shift) | value << shift;
            }
            case 5 -> {
                position = 0;
                failed = !transfer(value, now);
            }
            case 6 -> {
                count = Math.clamp(value, 1, MOST);
                position = 0;
            }
            case 7 -> {
                buffer[position] = (byte) value;
                position = (position + 1) % buffer.length;
            }
            default -> { }
        }
    }

    private boolean transfer(int command, long now) {
        if (tape == null || now < busyUntil || command != READ && command != WRITE || block + count > tape.geometry().totalSectors()) {
            return false;
        }
        double seconds = count / BLOCKS_PER_SECOND;
        if (block != head) {
            seconds += 0.5 + Math.abs(along(block) - along(head)) * SECONDS_PER_TRACK;
        }
        byte[] sector = new byte[DiskGeometry.SECTOR_SIZE];
        try {
            for (int i = 0; i < count; i++) {
                if (command == READ) {
                    tape.read(block + i, sector);
                    System.arraycopy(sector, 0, buffer, i * sector.length, sector.length);
                } else {
                    System.arraycopy(buffer, i * sector.length, sector, 0, sector.length);
                    tape.write(block + i, sector);
                }
            }
        } catch (IOException e) {
            return false;
        }
        head = block + count;
        busyUntil = now + (long) (seconds * Pit8253.FREQUENCY);
        return true;
    }

    /** Whether the tape moves. */
    boolean isMoving(long now) { return now < busyUntil; }

    @Override
    public void reset(long now) {
        block = position = 0;
        count = 1;
        failed = false;
        changed = true;
        busyUntil = 0;
        Arrays.fill(buffer, (byte) 0);
    }

    @Override
    public void save(DataOutput out) throws IOException {
        out.write(buffer);
        out.writeBoolean(changed);
        out.writeBoolean(failed);
        for (int value : new int[] {head, block, count, position}) {
            out.writeInt(value);
        }
        out.writeLong(busyUntil);
    }

    /** The cassette comes back only after this and rewinds nothing, see {@link Machine#insertTape}. */
    @Override
    public void load(DataInput in) throws IOException {
        in.readFully(buffer);
        changed = in.readBoolean();
        failed = in.readBoolean();
        head = in.readInt();
        block = in.readInt();
        count = in.readInt();
        position = in.readInt();
        busyUntil = in.readLong();
    }

    /** Puts the cassette back that was there when the computer fell asleep. */
    void resume(Disk same) { tape = same; }
}
