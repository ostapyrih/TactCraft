package tactcraft.console;

import java.util.zip.CRC32;

/**
 * What is on a small cartridge: a file as homebrew tools make it (.gb).
 * @param bankChip which chip switches the banks: 0 for none, 1, 2, 3 or 5
 * @param ram bytes
 * @param colours whether it can use the console with colours
 * @param onlyColours whether it needs that one
 * @param battery whether the cartridge remembers records
 */
public record PocketRom(byte[] program, int bankChip, int ram, boolean battery, boolean clock, boolean colours, boolean onlyColours, long id) {
    public static final int LARGEST = 1 << 20;
    /** So that a state always fits into what a player's computer may send. */
    private static final int MOST_RAM = 0x8000;

    /** @throws IllegalArgumentException with what is wrong with it, for the player */
    public static PocketRom of(byte[] file) {
        if (file.length < 0x8000) {
            throw new IllegalArgumentException("format");
        }
        int sum = 0;
        for (int i = 0x134; i < 0x14D; i++) {
            sum = sum - file[i] - 1;
        }
        if ((sum & 0xFF) != (file[0x14D] & 0xFF)) {
            throw new IllegalArgumentException("format");
        }
        if (file.length > LARGEST || Integer.bitCount(file.length) != 1) {
            throw new IllegalArgumentException("size");
        }
        int type = file[0x147] & 0xFF;
        int chip = switch (type) {
            case 0x00, 0x08, 0x09 -> 0;
            case 0x01, 0x02, 0x03 -> 1;
            case 0x05, 0x06 -> 2;
            case 0x0F, 0x10, 0x11, 0x12, 0x13 -> 3;
            case 0x19, 0x1A, 0x1B, 0x1C, 0x1D, 0x1E -> 5;
            default -> throw new IllegalArgumentException("mapper");
        };
        int ram = chip == 2 ? 512 : switch (file[0x149]) {
            case 0 -> 0;
            case 1 -> 0x800;
            case 2 -> 0x2000;
            case 3 -> 0x8000;
            default -> MOST_RAM + 1;
        };
        if (ram > MOST_RAM) {
            throw new IllegalArgumentException("size");
        }
        boolean battery = switch (type) {
            case 0x03, 0x06, 0x09, 0x0F, 0x10, 0x13, 0x1B, 0x1E -> true;
            default -> false;
        };
        CRC32 crc = new CRC32();
        crc.update(file);
        return new PocketRom(file, chip, ram, battery, type == 0x0F || type == 0x10, (file[0x143] & 0x80) != 0, (file[0x143] & 0xC0) == 0xC0, crc.getValue() << 24 | file.length);
    }

    /** Whether a file is meant for this console and not for the one at the television. */
    public static boolean looksLikeOne(byte[] file) { return file.length >= 0x8000 && !(file[0] == 'N' && file[1] == 'E' && file[2] == 'S'); }
}
