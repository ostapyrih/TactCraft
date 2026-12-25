package tactcraft.emulator;

public record DiskGeometry(int cylinders, int heads, int sectors) {
    public static final int SECTOR_SIZE = 512;

    /** The 20 MB MFM drive of an XT. */
    public static final DiskGeometry HARD_DISK_20MB = new DiskGeometry(615, 4, 17);

    /** The 40 MB MFM drive of an AT, as a Seagate ST-251. */
    public static final DiskGeometry HARD_DISK_40MB = new DiskGeometry(820, 6, 17);

    /** A 100 MB IDE drive, as a Conner CP3104. */
    public static final DiskGeometry HARD_DISK_100MB = new DiskGeometry(776, 8, 33);

    /** The 2 MB of memory that a palmtop uses as a disk. */
    public static final DiskGeometry PALMTOP_2MB = new DiskGeometry(122, 2, 17);

    public int totalSectors() {
        return cylinders * heads * sectors;
    }

    public long totalBytes() {
        return (long) totalSectors() * SECTOR_SIZE;
    }
}
