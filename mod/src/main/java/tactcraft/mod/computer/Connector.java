package tactcraft.mod.computer;

/** Physical connectors. A part fits a slot only when the connectors match, which is what separates the eras. */
public enum Connector {
    BOARD_XT(Kind.BOARD), BOARD_AT(Kind.BOARD), BOARD_386(Kind.BOARD),
    CPU_DIP40(Kind.CPU), CPU_PGA68(Kind.CPU), CPU_PGA132(Kind.CPU),
    BIOS_DIP28(Kind.BIOS),
    RAM_DIP(Kind.MEMORY), RAM_SIPP(Kind.MEMORY), RAM_SIMM(Kind.MEMORY),
    ISA_8(Kind.CARD),
    /** The long slot of an AT. The cards of an XT fit its front part. */
    ISA_16(Kind.CARD),
    BAY_FLOPPY_525(Kind.FLOPPY_DRIVE),
    /** Drives that only the controller of an AT can drive. */
    BAY_FLOPPY_AT(Kind.FLOPPY_DRIVE),
    /** Drives of 1.44 MB, which came with the 386. */
    BAY_FLOPPY_HD(Kind.FLOPPY_DRIVE),
    BAY_MFM(Kind.HARD_DISK), BAY_IDE(Kind.HARD_DISK), BAY_SCSI(Kind.HARD_DISK),
    PSU_XT(Kind.SUPPLY), PSU_AT(Kind.SUPPLY), PSU_SERVER(Kind.SUPPLY),
    /** A bay for a streamer, on the cable of the SCSI card. */
    BAY_TAPE(Kind.TAPE),
    FAN(Kind.FAN),
    UPS(Kind.UPS);

    /** What a part is for, in any era. */
    public enum Kind { BOARD, CPU, BIOS, MEMORY, CARD, FLOPPY_DRIVE, HARD_DISK, SUPPLY, FAN, UPS, TAPE }

    public final Kind kind;

    Connector(Kind kind) {
        this.kind = kind;
    }

    /** Whether a part with that connector goes into this one. */
    public boolean takes(Connector part) {
        return part == this || switch (this) {
            case ISA_16 -> part == ISA_8;
            case BAY_FLOPPY_AT -> part == BAY_FLOPPY_525;
            case BAY_FLOPPY_HD -> part == BAY_FLOPPY_525 || part == BAY_FLOPPY_AT;
            default -> false;
        };
    }

    public String translationKey() {
        return "connector.tactcraft." + name().toLowerCase(java.util.Locale.ROOT);
    }
}
