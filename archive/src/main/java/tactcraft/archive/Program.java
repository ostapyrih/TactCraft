package tactcraft.archive;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * What the archive knows about a program.
 *
 * @param name up to eight letters and digits, also the name of its directory
 * @param title one line about it
 * @param needs what it runs on, in the author's words
 * @param version counts from 1
 * @param changed when the last version came, milliseconds since 1970
 * @param files names as in DOS, with their sizes
 */
public record Program(String name, String title, String author, String needs, int version, long changed, Map<String, Integer> files) {
    public static final int NAME_LENGTH = 8, TITLE_LENGTH = 60, AUTHOR_LENGTH = 16, NEEDS_LENGTH = 20;

    public Program {
        files = Collections.unmodifiableMap(new TreeMap<>(files));
        if (!isName(name) || !isText(title, TITLE_LENGTH) || !isText(author, AUTHOR_LENGTH) || !isText(needs, NEEDS_LENGTH) || version < 1
                || files.isEmpty()) {
            throw new IllegalArgumentException("program " + name);
        }
        files.forEach((file, size) -> {
            if (!isFileName(file) || size == null || size < 0) {
                throw new IllegalArgumentException("file " + file);
            }
        });
    }

    public int size() { return files.values().stream().mapToInt(Integer::intValue).sum(); }

    /** Whether there is a cartridge for the 8-bit console among its files. */
    public boolean isGame() { return files.keySet().stream().anyMatch(Program::isCartridge); }

    static boolean isCartridge(String file) { return file.matches(".*\\.(NES|GB|GBC)"); }

    /** Whether a file is only for those who change the program. Of games pictures and music are in the cartridge. */
    static boolean isSource(String file, boolean game) {
        return file.matches(".*\\.(BAS|ASM|INC|C|H|PAS|OBJ|LST|MAK)") || file.equals("BUILD.BAT") || game && file.matches(".*\\.(TIL|SNG|BMP)");
    }

    boolean matches(String text) {
        String wanted = text.toUpperCase(Locale.ROOT);
        return (name + "\n" + title + "\n" + author).toUpperCase(Locale.ROOT).contains(wanted);
    }

    static boolean isName(String name) {
        return name != null && name.length() <= NAME_LENGTH && isFileName(name);
    }

    /** Printable ASCII, not empty. */
    static boolean isText(String text, int longest) {
        return text != null && !text.isBlank() && text.length() <= longest && text.chars().allMatch(c -> c >= ' ' && c < 127);
    }

    /** Eight and three characters that neither DOS nor the real computer gives a meaning. */
    static boolean isFileName(String name) {
        return name != null && name.matches("[A-Z0-9_-]{1,8}(\\.[A-Z0-9_-]{1,3})?")
                && !name.matches("(CON|PRN|AUX|NUL|CLOCK|COM[0-9]|LPT[0-9])(\\..*)?");
    }
}
