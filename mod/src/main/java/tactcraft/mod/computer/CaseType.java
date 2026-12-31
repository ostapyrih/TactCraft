package tactcraft.mod.computer;

import java.util.List;
import tactcraft.emulator.Processor;
import tactcraft.mod.Config;
import tactcraft.mod.block.KeyboardBlock;
import tactcraft.mod.computer.Connector.Kind;

/** The computers one can build. Each case has the connectors of its time, always at the same places. */
public enum CaseType {
    XT(Processor.I8086, 640, Connector.BOARD_XT, Connector.CPU_DIP40, Connector.RAM_DIP, Connector.ISA_8,
            Connector.BAY_FLOPPY_525, Connector.BAY_MFM, Connector.PSU_XT),
    AT(Processor.I80286, 4096, Connector.BOARD_AT, Connector.CPU_PGA68, Connector.RAM_SIPP, Connector.ISA_16,
            Connector.BAY_FLOPPY_AT, Connector.BAY_MFM, Connector.PSU_AT),
    TOWER(Processor.I80386, 16384, Connector.BOARD_386, Connector.CPU_PGA132, Connector.RAM_SIMM, Connector.ISA_16,
            Connector.BAY_FLOPPY_HD, Connector.BAY_IDE, Connector.PSU_AT),
    /** A 386 with SCSI, made to run day and night. */
    SERVER(Processor.I80386, 16384, Connector.BOARD_386, Connector.CPU_PGA132, Connector.RAM_SIMM, Connector.ISA_16,
            Connector.BAY_FLOPPY_HD, Connector.BAY_SCSI, Connector.PSU_SERVER);

    /** An AT has two short slots at the end of the row. */
    private static final int LONG_CARDS = 6;

    public final Processor processor;
    public final int maxRamKib;
    private final Connector board, cpu, memory, card, floppyDrive, hardDisk, supply;

    CaseType(Processor processor, int maxRamKib, Connector board, Connector cpu, Connector memory, Connector card,
             Connector floppyDrive, Connector hardDisk, Connector supply) {
        this.processor = processor;
        this.maxRamKib = maxRamKib;
        this.board = board;
        this.cpu = cpu;
        this.memory = memory;
        this.card = card;
        this.floppyDrive = floppyDrive;
        this.hardDisk = hardDisk;
        this.supply = supply;
    }

    /** What is in this place of a {@link CaseInventory}, which must not be one for floppies. */
    public Connector connector(int slot) {
        int position = CaseInventory.cardPosition(slot);
        return position >= 0 ? position < LONG_CARDS ? card : Connector.ISA_8 : switch (CaseInventory.kind(slot)) {
            case BOARD -> board;
            case CPU -> cpu;
            case BIOS -> Connector.BIOS_DIP28;
            case MEMORY -> memory;
            case CARD -> card;
            case FLOPPY_DRIVE -> floppyDrive;
            case HARD_DISK -> hardDisk;
            case SUPPLY -> supply;
            case FAN -> Connector.FAN;
            case UPS -> Connector.UPS;
            case TAPE -> Connector.BAY_TAPE;
        };
    }

    /** Instructions per second. */
    public int speed() {
        return (this == XT ? Config.XT_SPEED : this == AT ? Config.AT_SPEED : Config.SPEED_386).get();
    }

    public boolean takes(KeyboardBlock.Kind keyboard) {
        return switch (keyboard) {
            case XT -> this == XT;
            case AT -> this != XT;
            case PS2 -> hasPs2();
        };
    }

    /** Whether it has the small round sockets for a keyboard and a mouse. */
    public boolean hasPs2() { return isTower(); }

    /** Whether it stands on the floor, with its cards on top of each other. */
    public boolean isTower() { return this == TOWER || this == SERVER; }

    /** How many bays the front shows. The floppy drives are the upper two. */
    public int bays() { return this == SERVER ? 4 : this == TOWER ? 3 : 2; }

    public int hardDisks() { return this == SERVER ? 2 : 1; }

    public boolean hasTapeBay() { return this == SERVER; }

    static final List<Kind> PLACES = List.of(
            Kind.BOARD, Kind.CPU, Kind.BIOS, Kind.MEMORY, Kind.MEMORY, Kind.MEMORY, Kind.MEMORY,
            Kind.CARD, Kind.CARD, Kind.CARD, Kind.CARD, Kind.CARD,
            Kind.FLOPPY_DRIVE, Kind.FLOPPY_DRIVE, Kind.HARD_DISK, Kind.SUPPLY);
}
