package tactcraft.emulator;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** A terminal that understands the usual ANSI sequences: 80 by 25 green characters and a keyboard, with a serial line behind them. */
public final class Terminal {
    private static final int WIDTH = 80, HEIGHT = ScreenFrame.ROWS, TAB = 8;
    private static final byte NORMAL = 7;
    private static final int BOLD = 8, REVERSE = 0x70, UNDERLINED = 1;
    private static final int MOST_PARAMETERS = 8;

    private static final String PLAIN = "\0\0331234567890-=\b\tqwertyuiop[]\r\0asdfghjkl;'`\0\\zxcvbnm,./\0*\0 ";
    private static final String SHIFTED = "\0\033!@#$%^&*()_+\b\tQWERTYUIOP{}\r\0ASDFGHJKL:\"~\0|ZXCVBNM<>?\0*\0 ";
    private static final int CTRL = 0x1D, LEFT_SHIFT = 0x2A, RIGHT_SHIFT = 0x36, CAPS = 0x3A, F1 = 0x3B;
    /** From Home on, as they lie on the number pad. */
    private static final String[] PAD = {"\033[H", "\033[A", "\033[5~", "-", "\033[D", "", "\033[C", "+", "\033[F", "\033[B", "\033[6~", "\033[2~", "\177"};

    private enum State { TEXT, ESCAPE, SEQUENCE }

    private byte[] cells = new byte[WIDTH * HEIGHT * 2];
    private int column, row, savedColumn, savedRow;
    private int attribute = NORMAL;
    private State state = State.TEXT;
    private final int[] parameters = new int[MOST_PARAMETERS];
    private int count;
    private boolean shift, ctrl, caps;
    private boolean bell;
    /** What the lines last looked like, or null after a change. */
    private ScreenFrame frame;

    public Terminal() { clear(0, WIDTH * HEIGHT); }

    // ---- The screen ----

    public void receive(byte[] characters) {
        for (byte b : characters) {
            receive(b & 0xFF);
        }
        frame = null;
    }

    private void receive(int c) {
        if (c == 27) {
            state = State.ESCAPE;
        } else if (state == State.ESCAPE) {
            state = c == '[' ? State.SEQUENCE : State.TEXT;
            Arrays.fill(parameters, 0);
            count = 0;
            if (c == 'c') {
                reset();
            }
        } else if (state == State.SEQUENCE) {
            if (c >= '0' && c <= '9') {
                parameters[count] = Math.min(parameters[count] * 10 + c - '0', 999);
            } else if (c == ';') {
                count = Math.min(count + 1, MOST_PARAMETERS - 1);
            } else if (c >= '@') {
                state = State.TEXT;
                obey(c);
            }
        } else {
            print(c);
        }
    }

    private void print(int c) {
        switch (c) {
            case 0, 127 -> { }
            case 7 -> bell = true;
            case '\b' -> column = Math.max(0, column - 1);
            case '\t' -> column = Math.min(WIDTH - 1, (column / TAB + 1) * TAB);
            case '\n' -> nextLine();
            case 12 -> {
                clear(0, WIDTH * HEIGHT);
                column = row = 0;
            }
            case '\r' -> column = 0;
            default -> {
                int at = (row * WIDTH + column) * 2;
                cells[at] = (byte) c;
                cells[at + 1] = (byte) attribute;
                if (++column == WIDTH) {
                    column = 0;
                    nextLine();
                }
            }
        }
    }

    private void nextLine() {
        if (++row == HEIGHT) {
            row--;
            System.arraycopy(cells, WIDTH * 2, cells, 0, WIDTH * 2 * (HEIGHT - 1));
            clear(WIDTH * (HEIGHT - 1), WIDTH * HEIGHT);
        }
    }

    private void clear(int from, int to) {
        for (int i = from; i < to; i++) {
            cells[i * 2] = ' ';
            cells[i * 2 + 1] = NORMAL;
        }
    }

    private void obey(int command) {
        int first = parameters[0], many = Math.max(1, first), here = row * WIDTH + column;
        switch (command) {
            case 'A' -> row = Math.max(0, row - many);
            case 'B' -> row = Math.min(HEIGHT - 1, row + many);
            case 'C' -> column = Math.min(WIDTH - 1, column + many);
            case 'D' -> column = Math.max(0, column - many);
            case 'H', 'f' -> {
                row = Math.clamp(first - 1, 0, HEIGHT - 1);
                column = Math.clamp(parameters[1] - 1, 0, WIDTH - 1);
            }
            case 'J' -> {
                clear(first == 0 ? here : 0, first == 1 ? here + 1 : WIDTH * HEIGHT);
                if (first == 2) {  // as ANSI.SYS does
                    row = column = 0;
                }
            }
            case 'K' -> clear(first == 0 ? here : row * WIDTH, first == 1 ? here + 1 : (row + 1) * WIDTH);
            case 's' -> {
                savedRow = row;
                savedColumn = column;
            }
            case 'u' -> {
                row = savedRow;
                column = savedColumn;
            }
            case 'm' -> {
                for (int i = 0; i <= count; i++) {
                    colour(parameters[i]);
                }
            }
            default -> { }
        }
    }

    /** It has a single colour, so only the brightness and the inverse are left of the others. */
    private void colour(int code) {
        switch (code) {
            case 0 -> attribute = NORMAL;
            case 1 -> attribute |= BOLD;
            case 4 -> attribute = attribute & BOLD | UNDERLINED;
            case 7 -> attribute = attribute & BOLD | REVERSE;
            case 22 -> attribute &= ~BOLD;
            case 27 -> attribute = attribute & BOLD | NORMAL;
            default -> { }
        }
    }

    /** As it is after somebody has switched it on. */
    public void reset() {
        clear(0, WIDTH * HEIGHT);
        column = row = savedColumn = savedRow = 0;
        attribute = NORMAL;
        state = State.TEXT;
        shift = ctrl = caps = bell = false;
        frame = null;
    }

    /** Whether it was told to beep since the last call. */
    public boolean takeBell() {
        boolean was = bell;
        bell = false;
        return was;
    }

    /** The picture. The same object as before when nothing has changed. */
    public ScreenFrame frame() {
        if (frame == null) {
            frame = new ScreenFrame(VideoCard.MDA, 0x29, 0, WIDTH, row * WIDTH + column, cells.clone());
        }
        return frame;
    }

    // ---- The keyboard ----

    /** What it sends for a key, given as a scan code of an XT with 80h added when it goes up. */
    public byte[] key(int scanCode) {
        int key = scanCode & 0x7F;
        boolean down = scanCode < 0x80;
        if (key == LEFT_SHIFT || key == RIGHT_SHIFT) {
            shift = down;
        } else if (key == CTRL) {
            ctrl = down;
        } else if (key == CAPS && down) {
            caps = !caps;
        } else if (down && key >= F1 && key < F1 + 10) {
            return bytes(key < F1 + 4 ? "\033O" + (char) ('P' + key - F1) : "\033[" + new int[] {15, 17, 18, 19, 20, 21}[key - F1 - 4] + "~");
        } else if (down && key >= 0x47 && key < 0x47 + PAD.length) {
            return bytes(PAD[key - 0x47]);
        } else if (down && key < PLAIN.length() && PLAIN.charAt(key) != 0) {
            char plain = PLAIN.charAt(key), c = shift ^ (caps && Character.isLetter(plain)) ? SHIFTED.charAt(key) : plain;
            return new byte[] {(byte) (ctrl && c >= '@' ? c & 31 : c)};
        }
        return new byte[0];
    }

    /** What it sends for a text that a player brought. */
    public static byte[] typed(String text) {
        return bytes(text.replace("\r\n", "\r").replace('\n', '\r'));
    }

    private static byte[] bytes(String text) { return text.getBytes(StandardCharsets.ISO_8859_1); }

    // ---- Saving ----

    public byte[] save() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(cells);
        out.write(column);
        out.write(row);
        out.write(attribute);
        return out.toByteArray();
    }

    public void load(byte[] saved) {
        int size = WIDTH * HEIGHT * 2;
        if (saved.length == size + 3) {
            cells = Arrays.copyOf(saved, size);
            column = Math.clamp(saved[size], 0, WIDTH - 1);
            row = Math.clamp(saved[size + 1], 0, HEIGHT - 1);
            attribute = saved[size + 2];
            frame = null;
        }
    }
}
