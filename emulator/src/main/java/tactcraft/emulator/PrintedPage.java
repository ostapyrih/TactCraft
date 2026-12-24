package tactcraft.emulator;

import java.util.Arrays;

/**
 * The sheet in a dot matrix printer with 80 columns and 66 lines. Understands the control characters and the
 * lengths of the ESC/P commands that programs send; type styles and pictures leave no trace on the page.
 */
public final class PrintedPage {
    public static final int COLUMNS = 80, LINES = 66;
    private static final int TAB = 8, ESC = 27;

    /** What the machinery did for a character. */
    public enum Action {
        NOTHING, PRINT, RETURN, FEED,
        /** The sheet is full or was thrown out: take it with {@link #finish}. */
        PAGE
    }

    private final char[][] text = new char[LINES][COLUMNS];
    private int column, line;
    private boolean used;
    /** Bytes of a command that are still to come. Above zero they are skipped. */
    private int skip;
    /** The command that waits for a parameter, or 0. */
    private int command;
    private int parameter = -1;

    public PrintedPage() { clear(); }

    private void clear() {
        for (char[] row : text) {
            Arrays.fill(row, ' ');
        }
        column = line = 0;
        used = false;
    }

    /** Whether the sheet has moved or carries text. */
    public boolean isUsed() { return used; }

    /** Characters are those of code page 437. */
    public Action accept(int c) {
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
                boolean moved = column > 0;
                column = 0;
                yield moved ? Action.RETURN : Action.NOTHING;
            }
            case '\n', 11 -> feed();
            case '\f' -> {
                used = true;
                yield Action.PAGE;
            }
            case '\b' -> {
                column = Math.max(0, column - 1);
                yield Action.NOTHING;
            }
            case '\t' -> {
                column = Math.min(COLUMNS - 1, (column / TAB + 1) * TAB);
                yield Action.NOTHING;
            }
            default -> c < 32 || c == 127 ? Action.NOTHING : print((char) c);
        };
    }

    private Action feed() {
        used = true;
        line++;
        return line == LINES ? Action.PAGE : Action.FEED;
    }

    /** Prints one character. A line that is too long goes on in the next one. */
    private Action print(char c) {
        Action action = Action.PRINT;
        if (column == COLUMNS) {
            if (line == LINES - 1) {
                column = 0;  // no room for it: the last line is printed over, as when paper sticks
            } else {
                column = 0;
                action = feed();
            }
        }
        used = true;
        char old = text[line][column];
        if (old == ' ' || old == '_') {  // struck twice: an underline goes, a letter stays
            text[line][column] = c == ' ' ? old : c;
        } else if (c != ' ' && c != '_') {
            text[line][column] = c;
        }
        column++;
        return action;
    }

    /** Commands differ in how many bytes follow. */
    private void command(int c) {
        if (command == ESC) {
            command = 0;
            parameter = -1;
            switch (c) {
                case '-', 'W', 'S', 'A', 'J', '3', 'N', 'Q', 'R', 'U', 'k', 'x', 'l', 'r', 't', 'a', 'p', 's', 'i', '/', ' ', '!', 'j', 'w' ->
                        skip = 1;
                case '$', '\\', '?' -> skip = 2;
                case 'C', 'D', 'B', 'K', 'L', 'Y', 'Z', '*', '^' -> command = c;
                default -> { }
            }
        } else if (command == 'C') {
            command = 0;  // page length in lines, or a zero and then in inches
            skip = c == 0 ? 1 : 0;
        } else if (command == 'D' || command == 'B') {
            command = c == 0 ? 0 : command;  // tab stops up to a zero
        } else if (command == '*' || command == '^') {
            command = 'K';  // the density comes before the width
        } else if (parameter < 0) {
            parameter = c;
        } else {
            skip = parameter + 256 * c;
            command = 0;
        }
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

    /** The sheet as it is, for {@link #load}. */
    public String save() {
        StringBuilder page = new StringBuilder();
        for (char[] row : text) {
            page.append(row);
        }
        return page.toString();
    }

    public int position() { return used ? line * (COLUMNS + 1) + column : -1; }

    public void load(String saved, int position) {
        clear();
        if (saved.length() != LINES * COLUMNS || position < 0 || position >= LINES * (COLUMNS + 1)) {
            return;
        }
        for (int i = 0; i < LINES; i++) {
            saved.getChars(i * COLUMNS, (i + 1) * COLUMNS, text[i], 0);
        }
        line = position / (COLUMNS + 1);
        column = position % (COLUMNS + 1);
        used = true;
    }
}
