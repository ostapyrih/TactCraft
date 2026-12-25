package tactcraft.emulator;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** New memory cards are formatted for DOS already. */
public final class MemoryCards {
    private static final int ROOT_ENTRIES = 128, CLUSTER = 2;
    /** Where the code of a boot sector begins, and the words by which TactBIOS knows that it cannot start a computer. */
    private static final int CODE = 0x3E;
    private static final String MESSAGE = "This is not a bootable disk.";

    private MemoryCards() { }

    /** The complete contents of an empty card. */
    public static byte[] formatted(DiskGeometry geometry) {
        ByteBuffer card = ByteBuffer.allocate((int) geometry.totalBytes()).order(ByteOrder.LITTLE_ENDIAN);
        int clusters = geometry.totalSectors() / CLUSTER;
        int fat = (clusters * 3 / 2 + 3 + DiskGeometry.SECTOR_SIZE - 1) / DiskGeometry.SECTOR_SIZE;
        card.put(new byte[] {(byte) 0xEB, CODE - 2, (byte) 0x90}).put("TACTCARD".getBytes(StandardCharsets.US_ASCII));
        card.putShort((short) DiskGeometry.SECTOR_SIZE).put((byte) CLUSTER).putShort((short) 1).put((byte) 2);
        card.putShort((short) ROOT_ENTRIES).putShort((short) geometry.totalSectors()).put((byte) 0xF0).putShort((short) fat);
        card.putShort((short) geometry.sectors()).putShort((short) geometry.heads());
        card.put(CODE, new byte[] {(byte) 0xCD, 0x18});  // INT 18h: go on with the next drive
        card.put(CODE + 2, MESSAGE.getBytes(StandardCharsets.US_ASCII));
        card.putShort(510, (short) 0xAA55);
        for (int i = 0; i < 2; i++) {
            card.put((1 + i * fat) * DiskGeometry.SECTOR_SIZE, new byte[] {(byte) 0xF0, -1, -1});
        }
        return card.array();
    }
}
