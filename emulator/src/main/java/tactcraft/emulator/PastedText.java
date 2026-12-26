package tactcraft.emulator;

import java.text.Normalizer;

/**
 * Text from outside, made fit for a keyboard with US keys.
 *
 * @param text only characters that can be typed, lines end with CR
 * @param replaced how many characters became a question mark
 * @param cut whether the end is missing because it was too long
 */
public record PastedText(String text, int replaced, boolean cut) {
    /** Half of what the editor can hold. */
    public static final int LIMIT = 30_000;
    private static final int TAB = 8;

    /** The scan codes of a US keyboard, by the character without and with Shift. */
    private static final String PLAIN = "\0\0001234567890-=\0\0qwertyuiop[]\r\0asdfghjkl;'`\0\\zxcvbnm,./\0\0\0 ";
    private static final String SHIFTED = "\0\0!@#$%^&*()_+\0\0QWERTYUIOP{}\0\0ASDFGHJKL:\"~\0|ZXCVBNM<>?\0\0\0\0";

    public static PastedText of(String source) {
        String from = Normalizer.normalize(source.replace("\r\n", "\n").replace('\r', '\n'), Normalizer.Form.NFC);
        StringBuilder out = new StringBuilder();
        int replaced = 0, column = 0;
        for (int i = 0; i < from.length(); ) {
            int c = from.codePointAt(i);
            i += Character.charCount(c);
            String typed = typed(c, column);
            if (typed == null) {
                typed = "?";
                replaced++;
            }
            if (out.length() + typed.length() > LIMIT) {
                return new PastedText(out.toString(), replaced, true);
            }
            out.append(typed);
            column = c == '\n' ? 0 : column + typed.length();
        }
        return new PastedText(out.toString(), replaced, false);
    }

    /** Null when no key comes close. A tab becomes blanks, because the prompt of DOS completes names with that key. */
    private static String typed(int c, int column) {
        if (c >= ' ' && c < 0x7F) {
            return String.valueOf((char) c);
        }
        return switch (c) {
            case '\n' -> "\r";
            case '\t' -> " ".repeat(TAB - column % TAB);
            case 0xA0, 0x202F, 0x2009 -> " ";
            case 0x2018, 0x2019, 0x02BC -> "'";
            case 0x201C, 0x201D, 0x201E, 0xAB, 0xBB -> "\"";
            case 0x2010, 0x2011, 0x2012, 0x2013, 0x2014, 0x2212 -> "-";
            case 0x2026 -> "...";
            default -> {
                int type = Character.getType(c);
                if (type == Character.CONTROL || type == Character.FORMAT || type == Character.NON_SPACING_MARK) {
                    yield "";
                }
                char plain = Normalizer.normalize(Character.toString(c), Normalizer.Form.NFD).charAt(0);  // a letter without its accent
                yield plain >= ' ' && plain < 0x7F ? String.valueOf(plain) : null;
            }
        };
    }

    /** The scan code of the key for a character, with bit 8 set when it needs Shift; 0 when there is none. */
    static int key(char c) {
        if (c == 0) {
            return 0;
        }
        int plain = PLAIN.indexOf(c);
        return plain > 0 ? plain : Math.max(0, SHIFTED.indexOf(c)) == 0 ? 0 : SHIFTED.indexOf(c) | 0x100;
    }
}
