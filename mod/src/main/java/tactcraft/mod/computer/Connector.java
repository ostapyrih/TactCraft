package tactcraft.mod.computer;

/** Physical connectors. A part fits a slot only when the connectors match, which is what separates the eras. */
public enum Connector {
    BOARD_XT,
    CPU_DIP40,
    BIOS_DIP28,
    RAM_DIP,
    ISA_8,
    BAY_FLOPPY_525,
    BAY_MFM,
    PSU_XT,
    FAN,
    UPS;

    public String translationKey() {
        return "connector.tactcraft." + name().toLowerCase(java.util.Locale.ROOT);
    }
}
