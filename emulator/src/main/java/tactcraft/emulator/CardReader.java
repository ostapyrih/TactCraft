package tactcraft.emulator;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.Arrays;

/**
 * An ISA card with a slot for a memory card, for our driver CARDDRV.SYS.
 *
 * <p>Registers: 0 status (bit 0 card present, 1 changed since the last write to it, 2 protected, 3 the last command failed),
 * 1 always A5h, 2-3 size in sectors, 4-5 sector, 6 command (1 fetch the sector, 2 store it), 7 data, 512 bytes one after another.
 * Choosing a sector or a command begins with the first byte again.
 */
final class CardReader implements Card {
    private static final int PRESENT = 1, CHANGED = 2, PROTECTED = 4, FAILED = 8;

    private final byte[] buffer = new byte[DiskGeometry.SECTOR_SIZE];
    private Disk card;
    private boolean changed = true, failed;
    private int sector, position;

    @Override
    public IoPort port() { return IoPort.CARD_READER; }

    Disk insert(Disk next) {
        Disk previous = card;
        card = next;
        changed = true;
        return previous;
    }

    private int sectors() { return card == null ? 0 : card.geometry().totalSectors(); }

    @Override
    public int read(int register, long now) {
        return switch (register) {
            case 0 -> (card != null ? PRESENT : 0) | (changed ? CHANGED : 0) | (card != null && card.isReadOnly() ? PROTECTED : 0)
                    | (failed ? FAILED : 0);
            case 1 -> 0xA5;
            case 2 -> sectors() & 0xFF;
            case 3 -> sectors() >> 8;
            case 4 -> sector & 0xFF;
            case 5 -> sector >> 8;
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
            case 4 -> sector = sector & 0xFF00 | value;
            case 5 -> sector = sector & 0xFF | value << 8;
            case 6 -> {
                position = 0;
                failed = !transfer(value);
            }
            case 7 -> {
                buffer[position] = (byte) value;
                position = (position + 1) % buffer.length;
            }
            default -> { }
        }
    }

    private boolean transfer(int command) {
        if (sector >= sectors()) {
            return false;
        }
        try {
            if (command == 1) {
                card.read(sector, buffer);
            } else if (command == 2 && !card.isReadOnly()) {
                card.write(sector, buffer);
            } else {
                return false;
            }
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    @Override
    public void reset(long now) {
        sector = position = 0;
        failed = false;
        changed = true;
        Arrays.fill(buffer, (byte) 0);
    }

    @Override
    public void save(DataOutput out) throws IOException {
        out.write(buffer);
        out.writeBoolean(changed);
        out.writeBoolean(failed);
        out.writeShort(sector);
        out.writeShort(position);
    }

    @Override
    public void load(DataInput in) throws IOException {
        in.readFully(buffer);
        changed = in.readBoolean();
        failed = in.readBoolean();
        sector = in.readUnsignedShort();
        position = in.readUnsignedShort();
    }
}
