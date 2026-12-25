package tactcraft.emulator;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * A 3.5" floppy drive with a serial cable. It answers DRVLINK.SYS; drvlink.inc describes the language. It does not keep
 * an unfinished request when the world is saved: the driver asks again.
 */
public final class PortableDrive {
    /** What 115200 baud carry in a tick. */
    private static final int BYTES_PER_TICK = 115_200 / 10 / Machine.TICKS_PER_SECOND;
    private static final int REQUEST = 11, SUM_START = 0x4C44, MOST = 16, SECTOR = DiskGeometry.SECTOR_SIZE + 2;
    private static final int NO_UNIT = 2, NOT_READY = 3, BAD_DATA = 5, PROTECTED = 1, NO_SECTOR = 9, BROKEN = 13;
    /** Ticks for the motor to get up to speed, for a movement of the head, until the motor stops, and of silence that ends a request. */
    private static final int SPIN_UP = 8, SEEK = 2, MOTOR_TIME = 40, PATIENCE = 10;

    private final byte[] request = new byte[REQUEST + MOST * SECTOR];
    private int length, silence, wait, motor, medium = 1;
    private final ArrayDeque<Integer> answer = new ArrayDeque<>();
    private Disk floppy;
    private int cylinder;
    private boolean moved;

    /** Returns what was there before. */
    public Disk insert(Disk next) {
        Disk previous = floppy;
        floppy = next;
        medium = medium % 0xFFFE + 1;
        return previous;
    }

    /** Another number than after the last start, so that the computer does not trust what it remembers. */
    public void start(int number) { medium = Math.floorMod(number, 0xFFFE) + 1; }

    public boolean isTurning() { return motor > 0; }

    /** Whether the head moved since the last call. */
    public boolean takeMoved() {
        boolean was = moved;
        moved = false;
        return was;
    }

    /** Handles what the computer sent during a tick. */
    public void receive(List<SerialEvent> events) {
        for (SerialEvent event : events) {
            if (event.kind() != SerialEvent.Kind.DATA) {
                continue;
            }
            silence = 0;
            if (event.divisor() != 1 || event.format() != SerialEvent.FORMAT_8N1 || length == 0 && event.value() != 'D'
                    || length == 1 && event.value() != 'L') {
                length = 0;
                continue;
            }
            request[length++] = (byte) event.value();
            if (length == REQUEST && sum(0, REQUEST - 2) != word(REQUEST - 2)) {
                length = 0;
            } else if (length >= REQUEST && length == REQUEST + (request[2] == 'W' ? count() * SECTOR : 0)) {
                answer();
                length = 0;
            }
        }
    }

    /** What it sends in the next tick. */
    public List<SerialEvent> tick() {
        if (length > 0 && ++silence > PATIENCE) {
            length = 0;
        }
        motor = Math.max(0, motor - 1);
        if (wait > 0) {
            wait--;
            return List.of();
        }
        List<SerialEvent> out = new ArrayList<>();
        while (!answer.isEmpty() && out.size() < BYTES_PER_TICK) {
            out.add(SerialEvent.data(0, answer.remove(), 1, SerialEvent.FORMAT_8N1));
        }
        if (!out.isEmpty() && motor > 0) {
            motor = MOTOR_TIME;
        }
        return out;
    }

    private int word(int at) { return request[at] & 0xFF | (request[at + 1] & 0xFF) << 8; }

    private int count() { return Math.min(MOST, request[8] & 0xFF); }

    private int sum(int from, int to) {
        int sum = SUM_START;
        for (int i = from; i < to; i++) {
            sum += request[i] & 0xFF;
        }
        return sum & 0xFFFF;
    }

    private void answer() {
        answer.clear();
        if (request[3] != 0) {
            answer.add(NO_UNIT);
            return;
        }
        if (request[2] == 'I') {
            answer.add(0);
            answer.add(medium & 0xFF);
            answer.add(medium >> 8);
            return;
        }
        if (floppy == null || FloppyType.of(floppy.geometry()) != FloppyType.F720K) {
            answer.add(NOT_READY);
            return;
        }
        long first = word(4) | (long) word(6) << 16;
        if (first + count() > floppy.geometry().totalSectors()) {
            answer.add(NO_SECTOR);
            return;
        }
        turn((int) first);
        try {
            if (request[2] == 'R') {
                read((int) first);
            } else {
                answer.add(write((int) first));
            }
        } catch (IOException e) {
            answer.clear();
            answer.add(BROKEN);
        }
    }

    private void turn(int sector) {
        int target = (sector + count() - 1) / (floppy.geometry().heads() * floppy.geometry().sectors());
        wait = motor == 0 ? SPIN_UP : target != cylinder ? SEEK : 0;
        moved |= target != cylinder;
        cylinder = target;
        motor = MOTOR_TIME;
    }

    private void read(int first) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        byte[] sector = new byte[DiskGeometry.SECTOR_SIZE];
        data.write(0);
        for (int i = 0; i < count(); i++) {
            floppy.read(first + i, sector);
            data.writeBytes(sector);
            int sum = SUM_START;
            for (byte b : sector) {
                sum += b & 0xFF;
            }
            data.write(sum);
            data.write(sum >> 8);
        }
        for (byte b : data.toByteArray()) {
            answer.add(b & 0xFF);
        }
    }

    private int write(int first) throws IOException {
        if (floppy.isReadOnly()) {
            return PROTECTED;
        }
        for (int i = 0; i < count(); i++) {
            int from = REQUEST + i * SECTOR;
            if (sum(from, from + DiskGeometry.SECTOR_SIZE) != word(from + DiskGeometry.SECTOR_SIZE)) {
                return BAD_DATA;
            }
        }
        for (int i = 0; i < count(); i++) {
            int from = REQUEST + i * SECTOR;
            floppy.write(first + i, java.util.Arrays.copyOfRange(request, from, from + DiskGeometry.SECTOR_SIZE));
        }
        return 0;
    }
}
