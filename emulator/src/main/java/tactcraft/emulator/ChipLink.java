package tactcraft.emulator;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

/**
 * The socket and the memory of a device that takes a whole game: a programmer of chips, or a cartridge for trying games out.
 * The machine talks to it on its worker thread, the host looks after it on another.
 *
 * <p>The computer sends bytes with STROBE, as to a printer. A command is "TC" and a letter; the low line INIT forgets everything
 * that has not ended. While an answer waits, the line of the error is high and the four lines above carry half a byte, the low
 * half first; AUTO FEED goes on to the next half. Without an answer the status is {@link #IDLE}, which no printer says.
 */
public final class ChipLink implements ParallelDevice {
    public static final int PROGRAMMER = 1, CARTRIDGE = 2;
    /** A chip of 128 KB, and the head of the file. */
    public static final int LARGEST = 128 * 1024 + 16;
    static final int IDLE = 0xA0;
    /** Answers to a file. */
    public static final int OK = 0, BAD_SUM = 1, TOO_LARGE = 2, REFUSED = 3, FORBIDDEN = 4;
    private static final int NAME = 8;

    /** What the computer has sent. */
    public record File(String name, byte[] data) { }

    /** Looks at a file: one of the answers. */
    public interface Judge {
        int judge(byte[] file);
    }

    private final int kind;
    private final Judge judge;
    private boolean on, strobe, feed;
    private byte[] command = new byte[0];
    private ByteArrayOutputStream data;
    private int expected, sum;
    private String name = "";
    private byte[] answer = {};
    private int half;
    // For the host
    private File file;
    private int copies;
    private boolean stop;
    private byte[] chip = {};
    private final byte[] state = new byte[5];

    public ChipLink(int kind, Judge judge) {
        this.kind = kind;
        this.judge = judge;
    }

    // ---- The computer ----

    @Override
    public synchronized void write(int value, int control, long now) {
        boolean pulse = (control & STROBE) != 0, next = (control & AUTO_FEED) != 0;
        if (!on) {
            strobe = pulse;
            feed = next;
            return;
        }
        if ((control & INIT) == 0) {
            forget();
        } else if (pulse && !strobe) {
            accept(value);
        } else if (next && !feed && half < answer.length * 2) {
            half++;
        }
        strobe = pulse;
        feed = next;
    }

    @Override
    public synchronized int status(long now) {
        if (!on) {
            return 0;
        }
        if (half >= answer.length * 2) {
            return IDLE;
        }
        int b = answer[half / 2] & 0xFF;
        return ((half & 1) == 0 ? b & 15 : b >> 4) << 4 | NO_ERROR;
    }

    private void forget() {
        command = new byte[0];
        data = null;
        answer = new byte[0];
        half = 0;
    }

    private void answer(byte... bytes) {
        forget();
        answer = bytes;
    }

    private void accept(int value) {
        if (data != null) {
            if (data.size() < expected) {
                data.write(value);
                sum += value;
                return;
            }
        }
        command = Arrays.copyOf(command, command.length + 1);
        command[command.length - 1] = (byte) value;
        if (command.length == 1 && value != 'T' || command.length == 2 && value != 'C') {
            command = new byte[0];  // something meant for a printer
        } else if (command.length >= 3) {
            execute(command[2]);
        }
    }

    private void execute(int letter) {
        switch (letter) {
            case 'I' -> answer((byte) 'G', (byte) kind);
            case 'S' -> answer(state.clone());
            case 'X' -> {
                stop = true;
                copies = 0;
                answer((byte) OK);
            }
            case 'B' -> {
                if (command.length == 4) {
                    copies = command[3] & 0xFF;
                    stop = false;
                    state[0] = 1;  // until the host reports: what was before is over
                    state[2] = command[3];
                    state[3] = 0;
                    state[4] = 0;
                    answer((byte) OK);
                }
            }
            case 'R' -> {
                int size = chip.length, total = 0;
                byte[] all = new byte[size + 6];
                for (int i = 0; i < size; i++) {
                    all[4 + i] = chip[i];
                    total += chip[i] & 0xFF;
                }
                for (int i = 0; i < 4; i++) {
                    all[i] = (byte) (size >> 8 * i);
                }
                all[size + 4] = (byte) total;
                all[size + 5] = (byte) (total >> 8);
                answer(all);
            }
            case 'W' -> receive();
            default -> forget();
        }
    }

    /** The size in four bytes, a name of eight characters, the file, and the sum of its bytes in two. */
    private void receive() {
        int head = 3 + 4 + NAME;
        if (command.length == head) {
            expected = 0;
            for (int i = 0; i < 4; i++) {
                expected |= (command[3 + i] & 0xFF) << 8 * i;
            }
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < NAME; i++) {
                char c = (char) (command[7 + i] & 0xFF);
                text.append(c > ' ' && c < 127 ? c : ' ');
            }
            name = text.toString().trim();
            if (expected <= 0 || expected > LARGEST) {
                answer((byte) TOO_LARGE);
            } else {
                data = new ByteArrayOutputStream(expected);
                sum = 0;
            }
        } else if (command.length == head + 2) {
            if (((command[head] & 0xFF) | (command[head + 1] & 0xFF) << 8) != (sum & 0xFFFF)) {
                answer((byte) BAD_SUM);
                return;
            }
            byte[] bytes = data.toByteArray();
            int verdict = judge.judge(bytes);
            if (verdict == OK) {
                file = new File(name, bytes);
                copies = 0;
            }
            answer((byte) verdict);
        }
    }

    // ---- The host ----

    public synchronized void setOn(boolean on) {
        if (this.on && !on) {
            forget();
            file = null;
            copies = 0;
        }
        this.on = on;
    }

    /** What the computer hears when it asks: whether it works, blank chips, chips still to write, chips written, and what is wrong. */
    public synchronized void report(boolean busy, int blank, int left, int done, int problem) {
        int[] values = {busy ? 1 : 0, blank, left, done, problem};
        for (int i = 0; i < state.length; i++) {
            state[i] = (byte) Math.min(255, values[i]);
        }
    }

    /** What can be read back. */
    public synchronized void setChip(byte[] contents) { chip = contents; }

    /** A new file for a cartridge, once. */
    public synchronized File takeFile() {
        File taken = file;
        file = null;
        return taken;
    }

    /** What was sent last, for as many copies as {@link #takeCopies()} says. */
    public synchronized File file() { return file; }

    public synchronized int takeCopies() {
        int taken = copies;
        copies = 0;
        return taken;
    }

    public synchronized boolean takeStop() {
        boolean taken = stop;
        stop = false;
        return taken;
    }
}
