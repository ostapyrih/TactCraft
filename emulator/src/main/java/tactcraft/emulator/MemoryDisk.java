package tactcraft.emulator;

/** A disk image held in memory. Suits floppies. */
public final class MemoryDisk implements Disk {
    private final DiskGeometry geometry;
    private final byte[] image;
    private final boolean readOnly;

    public MemoryDisk(DiskGeometry geometry, byte[] image, boolean readOnly) {
        if (image.length != geometry.totalBytes()) {
            throw new IllegalArgumentException("image has " + image.length + " bytes, expected " + geometry.totalBytes());
        }
        this.geometry = geometry;
        this.image = image;
        this.readOnly = readOnly;
    }

    /** A blank, unformatted disk. */
    public static MemoryDisk blank(DiskGeometry geometry) {
        return new MemoryDisk(geometry, new byte[(int) geometry.totalBytes()], false);
    }

    @Override public DiskGeometry geometry() { return geometry; }

    @Override public boolean isReadOnly() { return readOnly; }

    @Override
    public void read(int sector, byte[] buffer) {
        System.arraycopy(image, sector * DiskGeometry.SECTOR_SIZE, buffer, 0, DiskGeometry.SECTOR_SIZE);
    }

    @Override
    public void write(int sector, byte[] buffer) {
        System.arraycopy(buffer, 0, image, sector * DiskGeometry.SECTOR_SIZE, DiskGeometry.SECTOR_SIZE);
    }

    /** The live image, not a copy. */
    public byte[] image() { return image; }
}
