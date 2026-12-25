package tactcraft.emulator;

import java.time.LocalDateTime;
import java.util.List;

/** Drives a machine like a person at the keyboard. */
final class Console {
    private static final String PLAIN = "\0\0331234567890-=\b\tqwertyuiop[]\r\0asdfghjkl;'`\0\\zxcvbnm,./\0*\0 ";
    private static final String SHIFT = "\0\0!@#$%^&*()_+\0\0QWERTYUIOP{}\0\0ASDFGHJKL:\"~\0|ZXCVBNM<>?\0\0\0\0";
    private static final int LEFT_SHIFT = 0x2A;

    final Machine machine;
    long ticks;
    long executed;

    Console(Machine machine) {
        this.machine = machine;
    }

    static Machine.Config config(int speed, FloppyType drive, List<Disk> hardDisks, byte[] cmos) {
        return new Machine.Config(speed, 640, VideoCard.CGA, List.of(drive), hardDisks, cmos,
                () -> LocalDateTime.of(1990, 12, 24, 10, 30, 15));
    }

    void run(int count) {
        for (int i = 0; i < count; i++) {
            executed += machine.runTick();
            ticks++;
        }
    }

    void press(int scanCode) {
        machine.key(scanCode);
        run(1);
        machine.key(scanCode | 0x80);
        run(1);
    }

    void restart() {
        int[] ctrlAltDel = {0x1D, 0x38, 0x53};
        for (int key : ctrlAltDel) {
            machine.key(key);
        }
        run(2);
        for (int key : ctrlAltDel) {
            machine.key(key | 0x80);
        }
        await("TactBIOS", 5);
    }

    void type(String text) {
        for (char c : text.toCharArray()) {
            int plain = PLAIN.indexOf(c);
            if (plain > 0) {
                press(plain);
            } else {
                machine.key(LEFT_SHIFT);
                press(SHIFT.indexOf(c));
                machine.key(LEFT_SHIFT | 0x80);
            }
        }
    }

    String screen() {
        ScreenFrame frame = machine.frame();
        if (frame.isBlank() || frame.isGraphics()) {
            return "";
        }
        StringBuilder text = new StringBuilder();
        for (int row = 0; row < frame.rows(); row++) {
            StringBuilder line = new StringBuilder();
            for (int column = 0; column < frame.columns(); column++) {
                int c = frame.data()[frame.text() + (row * frame.columns() + column) * 2] & 0xFF;
                line.append(c == 0 ? ' ' : c < 127 && c >= 32 ? (char) c : '#');
            }
            text.append(line.toString().stripTrailing()).append('\n');
        }
        return text.toString();
    }

    /** Runs until the text is on the screen. Fails after the given number of simulated seconds. */
    void await(String text, int seconds) {
        for (int i = 0; i < seconds * Machine.TICKS_PER_SECOND; i++) {
            if (screen().contains(text)) {
                return;
            }
            run(1);
        }
        throw new AssertionError("\"" + text + "\" did not appear within " + seconds + " s:\n" + screen());
    }
}
