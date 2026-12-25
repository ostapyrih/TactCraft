package tactcraft.emulator;

/** Floppy formats and the drives named after them, and the memory card that a palmtop uses like a floppy. */
public enum FloppyType {
    F360K(1, false, new DiskGeometry(40, 2, 9)),
    F1200K(2, false, new DiskGeometry(80, 2, 15)),
    F720K(3, true, new DiskGeometry(80, 2, 9)),
    F1440K(4, true, new DiskGeometry(80, 2, 18)),
    CARD(5, false, DiskGeometry.CARD_1MB);

    /** Drive type number of INT 13h, function 8. */
    final int code;
    private final boolean small;
    private final DiskGeometry geometry;

    FloppyType(int code, boolean small, DiskGeometry geometry) {
        this.code = code;
        this.small = small;
        this.geometry = geometry;
    }

    public DiskGeometry geometry() { return geometry; }

    /** Nothing turns or moves in a card. */
    public boolean isCard() { return this == CARD; }

    /** Whether a drive of this type can use a floppy: same size of disk, and not a denser format. */
    public boolean reads(FloppyType floppy) {
        if (isCard() || floppy.isCard()) {
            return this == floppy;
        }
        return small == floppy.small && floppy.geometry.totalSectors() <= geometry.totalSectors();
    }

    /** The format with this geometry, or null. */
    public static FloppyType of(DiskGeometry geometry) {
        for (FloppyType type : values()) {
            if (type.geometry.equals(geometry)) {
                return type;
            }
        }
        return geometry.equals(DiskGeometry.CARD_512K) ? CARD : null;
    }
}
