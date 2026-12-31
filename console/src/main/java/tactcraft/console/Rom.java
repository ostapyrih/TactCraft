package tactcraft.console;

import java.util.Arrays;
import java.util.zip.CRC32;

/**
 * What is on a cartridge: a file as homebrew tools make it (.nes).
 * @param program 16 KB pieces
 * @param pictures 8 KB pieces, or empty when the cartridge has RAM for them
 * @param battery whether the cartridge remembers records
 */
public record Rom(int mapper, byte[] program, byte[] pictures, boolean vertical, boolean fourScreens, boolean battery, long id) {
    public static final int LARGEST = 16 + 512 * 1024 + 256 * 1024;

    /** @throws IllegalArgumentException with what is wrong with it, for the player */
    public static Rom of(byte[] file) {
        if (file.length < 16 || file[0] != 'N' || file[1] != 'E' || file[2] != 'S' || file[3] != 0x1A) {
            throw new IllegalArgumentException("format");
        }
        int program = (file[4] & 0xFF) * 0x4000, pictures = (file[5] & 0xFF) * 0x2000;
        boolean newFormat = (file[7] & 0x0C) == 8;
        // Old tools left their name in the bytes behind
        int mapper = (file[6] & 0xFF) >> 4 | (newFormat || file[12] == 0 && file[13] == 0 && file[14] == 0 && file[15] == 0 ? file[7] & 0xF0 : 0);
        int start = 16 + ((file[6] & 4) != 0 ? 512 : 0);
        if (program == 0 || program > 512 * 1024 || pictures > 256 * 1024 || Integer.bitCount(program) != 1 || Integer.bitCount(pictures) > 1
                || file.length < start + program + pictures || newFormat && file[9] != 0) {
            throw new IllegalArgumentException("size");
        }
        if (!Mapper.isKnown(mapper) || newFormat && (file[8] & 0x0F) != 0) {
            throw new IllegalArgumentException("mapper");
        }
        CRC32 sum = new CRC32();
        sum.update(file);
        return new Rom(mapper, Arrays.copyOfRange(file, start, start + program), Arrays.copyOfRange(file, start + program, start + program + pictures),
                (file[6] & 1) != 0, (file[6] & 8) != 0, (file[6] & 2) != 0, sum.getValue() << 24 | file.length);
    }
}
