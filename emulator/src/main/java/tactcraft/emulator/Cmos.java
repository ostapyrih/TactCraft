package tactcraft.emulator;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.function.Supplier;

/** Real-time clock and battery-backed settings (MC146818). Years 80-99 are 19xx, the rest 20xx. */
final class Cmos {
    private final Supplier<LocalDateTime> clock;
    private final byte[] storage;
    private Duration offset = Duration.ZERO;
    private int index;

    /** @param storage 128 bytes that outlive the machine */
    Cmos(Supplier<LocalDateTime> clock, byte[] storage) {
        this.clock = clock;
        this.storage = storage;
    }

    void select(int value) { index = value & 0x7F; }

    int read() {
        LocalDateTime t = clock.get().plus(offset);
        return switch (index) {
            case 0 -> bcd(t.getSecond());
            case 2 -> bcd(t.getMinute());
            case 4 -> bcd(t.getHour());
            case 6 -> t.getDayOfWeek().getValue() % 7 + 1;
            case 7 -> bcd(t.getDayOfMonth());
            case 8 -> bcd(t.getMonthValue());
            case 9 -> bcd(t.getYear() % 100);
            case 0x0A -> 0x26;
            case 0x0B -> 0x02;
            case 0x0D -> 0x80;
            case 0x32 -> bcd(t.getYear() / 100);
            default -> storage[index] & 0xFF;
        };
    }

    void write(int value) {
        LocalDateTime now = clock.get().plus(offset);
        int v = (value >> 4) * 10 + (value & 15);
        LocalDateTime t = switch (index) {
            case 0 -> now.withSecond(Math.min(v, 59));
            case 2 -> now.withMinute(Math.min(v, 59));
            case 4 -> now.withHour(Math.min(v, 23));
            case 7 -> now.withDayOfMonth(Math.clamp(v, 1, YearMonth.from(now).lengthOfMonth()));
            case 8 -> now.withMonth(Math.clamp(v, 1, 12));
            case 9 -> now.withYear(v >= 80 ? 1900 + v : 2000 + v % 100);
            default -> null;
        };
        if (t != null) {
            offset = offset.plus(Duration.between(now, t));
        } else if (index > 0x0D && index != 0x32) {
            storage[index] = (byte) value;
        }
    }

    /** The battery-backed bytes are not included: they belong to the host. */
    void save(DataOutput out) throws IOException {
        out.writeLong(offset.toSeconds());
        out.writeByte(index);
    }

    void load(DataInput in) throws IOException {
        offset = Duration.ofSeconds(in.readLong());
        index = in.readUnsignedByte();
    }

    private static int bcd(int v) { return v / 10 << 4 | v % 10; }
}
