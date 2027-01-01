package tactcraft.emulator;

import java.util.Arrays;

/**
 * The sheet in a dot matrix printer: 80 columns and 66 lines of text, and pictures of dots. Understands the control
 * characters and the ESC/P commands that programs send; type styles leave no trace on the page.
 */
public final class PrintedPage {
    public static final int COLUMNS = 80, LINES = 66;
    /** Of the picture: 72 dots in an inch, both ways. */
    public static final int WIDTH = 576, HEIGHT = 792;
    /** Bytes of a picture: two dots in each, the left one in the upper half. */
    public static final int PICTURE_SIZE = WIDTH * HEIGHT / 2;
    /** Inks as they mix on paper. Printing one over the other adds them up; all together are black. */
    public static final int MAGENTA = 1, CYAN = 2, YELLOW = 4, BLACK = 7;

    /** A sticker: square, with a line for its name below the picture. */
    public static final int LABEL = 32;
    private static final int LABEL_LINES = 4;

    private static final int TAB = 8, ESC = 27, DOTS_IN_LINE = HEIGHT / LINES;
    /** The head moves in steps so small that all densities fit in. */
    private static final int STEPS = 5760, STEPS_IN_COLUMN = STEPS / COLUMNS, STEPS_IN_DOT = STEPS / WIDTH;
    /** Dots in a line for each mode of ESC *. */
    private static final int[] DENSITY = {480, 960, 960, 1920, 640, 576, 720, 1152};

    /** What the machinery did for a character. */
    public enum Action {
        NOTHING, PRINT, RETURN, FEED,
        /** The sheet is full or was thrown out: take it with {@link #finish}. */
        PAGE,
        /** One of the many columns of a picture. */
        DOTS
    }

    private final char[][] text = new char[LINES][COLUMNS];
    /** One ink for each dot, or null as long as there is no picture. */
    private byte[] dots;
    private boolean colourRibbon, label;
    private int x, y;
    private boolean used;
    private int spacing = DOTS_IN_LINE, ink = BLACK;
    /** Bytes of a command that are still to come. Above zero they are skipped. */
    private int skip;
    /** Columns of a picture that are still to come. */
    private int columns;
    /** How far the head goes for each of them. */
    private int step;
    /** The command that waits for a parameter, or 0. */
    private int command;
    private int parameter = -1;

    public PrintedPage() { clear(); }

    private void clear() {
        for (char[] row : text) {
            Arrays.fill(row, ' ');
        }
        dots = null;
        x = y = 0;
        used = false;
    }

    /** With a black ribbon all inks are black. */
    public void setColourRibbon(boolean colour) { colourRibbon = colour; }

    /** Whether there is a sticker in the printer instead of a sheet. */
    public void setLabel(boolean label) { this.label = label; }

    private int height() { return (label ? LABEL_LINES : LINES) * DOTS_IN_LINE; }

    /** Whether the sheet has moved or carries something. */
    public boolean isUsed() { return used; }

    /** Characters are those of code page 437. */
    public Action accept(int c) {
        if (columns > 0) {
            columns--;
            column(c);
            return Action.DOTS;
        }
        if (skip > 0) {
            skip--;
            return Action.NOTHING;
        }
        if (command != 0) {
            command(c);
            return Action.NOTHING;
        }
        return switch (c) {
            case ESC -> {
                command = ESC;
                yield Action.NOTHING;
            }
            case '\r' -> {
                boolean moved = x > 0;
                x = 0;
                yield moved ? Action.RETURN : Action.NOTHING;
            }
            case '\n', 11 -> feed();
            case '\f' -> {
                used = true;
                yield Action.PAGE;
            }
            case '\b' -> {
                x = Math.max(0, x - STEPS_IN_COLUMN);
                yield Action.NOTHING;
            }
            case '\t' -> {
                x = Math.min(COLUMNS - 1, (x / STEPS_IN_COLUMN / TAB + 1) * TAB) * STEPS_IN_COLUMN;
                yield Action.NOTHING;
            }
            default -> c < 32 || c == 127 ? Action.NOTHING : print((char) c);
        };
    }

    private Action feed() {
        used = true;
        y += spacing;
        return y >= height() ? Action.PAGE : Action.FEED;
    }

    /** Prints one character. A line that is too long goes on in the next one. */
    private Action print(char c) {
        Action action = Action.PRINT;
        if (x > STEPS - STEPS_IN_COLUMN) {
            x = 0;
            if (y + spacing < height()) {
                action = feed();
            }  // or else the last line is printed over, as when paper sticks
        }
        used = true;
        int line = y / DOTS_IN_LINE, column = x / STEPS_IN_COLUMN;
        char old = text[line][column];
        if (old == ' ' || old == '_') {  // struck twice: an underline goes, a letter stays
            text[line][column] = c == ' ' ? old : c;
        } else if (c != ' ' && c != '_') {
            text[line][column] = c;
        }
        x += STEPS_IN_COLUMN;
        return action;
    }

    /** Eight pins of the head, the highest bit on top. */
    private void column(int pins) {
        used = true;
        if (pins != 0 && x < STEPS) {
            if (dots == null) {
                dots = new byte[WIDTH * HEIGHT];
            }
            for (int pin = 0; pin < 8 && y + pin < height(); pin++) {
                if ((pins & 0x80 >> pin) != 0) {
                    dots[(y + pin) * WIDTH + x / STEPS_IN_DOT] |= (byte) (colourRibbon ? ink : BLACK);
                }
            }
        }
        x = Math.min(STEPS, x + step);
    }

    /** Commands differ in how many bytes follow. */
    private void command(int c) {
        switch (command) {
            case ESC -> {
                command = 0;
                parameter = -1;
                switch (c) {
                    case '@' -> {
                        spacing = DOTS_IN_LINE;
                        ink = BLACK;
                    }
                    case '0' -> spacing = 9;
                    case '1' -> spacing = 7;
                    case '2' -> spacing = DOTS_IN_LINE;
                    case '-', 'W', 'S', 'J', 'N', 'Q', 'R', 'U', 'k', 'x', 'l', 't', 'a', 'p', 's', 'i', '/', ' ', '!', 'j', 'w' -> skip = 1;
                    case '$', '\\', '?' -> skip = 2;
                    case 'K' -> picture(0);
                    case 'L' -> picture(1);
                    case 'Y' -> picture(2);
                    case 'Z' -> picture(3);
                    case 'A', '3', 'r', 'C', 'D', 'B', '*', '^' -> command = c;
                    default -> { }
                }
            }
            case 'A' -> {
                spacing = Math.max(1, c & 0x7F);
                command = 0;
            }
            case '3' -> {
                spacing = Math.max(1, c / 3);  // it counts in thirds of our dots
                command = 0;
            }
            case 'r' -> {
                ink = c >= 1 && c <= 6 ? c : BLACK;  // 3 violet, 5 orange, 6 green are two inks each
                command = 0;
            }
            case 'C' -> {
                command = 0;  // page length in lines, or a zero and then in inches
                skip = c == 0 ? 1 : 0;
            }
            case 'D', 'B' -> command = c == 0 ? 0 : command;  // tab stops up to a zero
            case '*' -> picture(c < DENSITY.length ? c : 0);
            case '^' -> {
                step = 0;  // nine pins, two bytes for each column: too rare
                command = 'K';
            }
            default -> {  // 'K': how many columns
                if (parameter < 0) {
                    parameter = c;
                } else if (step == 0) {
                    skip = 2 * (parameter + 256 * c);
                    command = 0;
                } else {
                    columns = parameter + 256 * c;
                    command = 0;
                }
            }
        }
    }

    private void picture(int mode) {
        step = STEPS / DENSITY[mode];
        command = 'K';
    }

    /** Takes the sheet out and puts in the next one. Lines end without spaces. */
    public String finish() {
        StringBuilder page = new StringBuilder();
        for (char[] row : text) {
            page.append(new String(row).stripTrailing()).append('\n');
        }
        clear();
        return page.toString().stripTrailing();
    }

    /** What is on the sheet besides letters: {@link #PICTURE_SIZE} bytes, or none. */
    public byte[] picture() {
        if (dots == null) {
            return new byte[0];
        }
        byte[] packed = new byte[PICTURE_SIZE];
        for (int i = 0; i < dots.length; i++) {
            packed[i / 2] |= (byte) (dots[i] << (i % 2 == 0 ? 4 : 0));
        }
        return packed;
    }

    /** The picture of a sticker: an ink for each of its dots. */
    public byte[] label() {
        byte[] picture = new byte[LABEL * LABEL];
        for (int row = 0; row < LABEL && dots != null; row++) {
            System.arraycopy(dots, row * WIDTH, picture, row * LABEL, LABEL);
        }
        return picture;
    }

    /** The letters of the sheet as they are, for {@link #load}. */
    public String save() {
        StringBuilder page = new StringBuilder();
        for (char[] row : text) {
            page.append(row);
        }
        return page.toString();
    }

    /** Where the head is and what it waits for. */
    public int[] state() { return new int[] {used ? 1 : 0, x, y, spacing, ink, skip, columns, step, command, parameter}; }

    /** Damaged states leave an empty sheet. */
    public void load(String saved, byte[] picture, int[] state) {
        clear();
        if (state.length != 10 || saved.length() != LINES * COLUMNS || state[1] < 0 || state[1] > STEPS || state[2] < 0 || state[2] >= HEIGHT
                || state[3] < 1 || state[3] > 127 || state[5] < 0 || state[6] < 0 || state[7] < 0) {
            return;
        }
        for (int i = 0; i < LINES; i++) {
            saved.getChars(i * COLUMNS, (i + 1) * COLUMNS, text[i], 0);
        }
        if (picture.length == PICTURE_SIZE) {
            dots = new byte[WIDTH * HEIGHT];
            for (int i = 0; i < dots.length; i++) {
                dots[i] = (byte) (picture[i / 2] >> (i % 2 == 0 ? 4 : 0) & BLACK);
            }
        }
        used = state[0] != 0;
        x = state[1];
        y = state[2];
        spacing = state[3];
        ink = state[4] & BLACK;
        skip = state[5];
        columns = state[6];
        step = state[7];
        command = state[8];
        parameter = state[9];
    }

    /** For sheets from before there were pictures. @param position line * 81 + column */
    public void load(String saved, int position) {
        int column = position % (COLUMNS + 1), line = position / (COLUMNS + 1);
        load(saved, new byte[0], position < 0 ? new int[0]
                : new int[] {1, column * STEPS_IN_COLUMN, line * DOTS_IN_LINE, DOTS_IN_LINE, BLACK, 0, 0, 0, 0, -1});
    }
}
