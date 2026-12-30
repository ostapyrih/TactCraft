package tactcraft.emulator;

public record DiskGeometry(int cylinders, int heads, int sectors) {
    public static final int SECTOR_SIZE = 512;

    /** The 20 MB MFM drive of an XT. */
    public static final DiskGeometry HARD_DISK_20MB = new DiskGeometry(615, 4, 17);

    /** The 40 MB MFM drive of an AT, as a Seagate ST-251. */
    public static final DiskGeometry HARD_DISK_40MB = new DiskGeometry(820, 6, 17);

    /** A 100 MB IDE drive, as a Conner CP3104. */
    public static final DiskGeometry HARD_DISK_100MB = new DiskGeometry(776, 8, 33);

    /** A 300 MB SCSI drive. The adapter shows any disk as 64 heads with 32 sectors, so a cylinder is 1 MB. */
    public static final DiskGeometry HARD_DISK_300MB = new DiskGeometry(300, 64, 32);

    /** The 2 MB of memory that a palmtop uses as a disk. */
    public static final DiskGeometry PALMTOP_2MB = new DiskGeometry(122, 2, 17);

    /** Memory cards: small enough for FAT12, with clusters of 1 KB. */
    public static final DiskGeometry CARD_512K = new DiskGeometry(32, 2, 16), CARD_1MB = new DiskGeometry(64, 2, 16);

    /** A cassette with 150 MB. The streamer knows only the number of its blocks. */
    public static final DiskGeometry TAPE_150MB = new DiskGeometry(150, 64, 32);

    public int totalSectors() {
        return cylinders * heads * sectors;
    }

    public long totalBytes() {
        return (long) totalSectors() * SECTOR_SIZE;
    }
}
