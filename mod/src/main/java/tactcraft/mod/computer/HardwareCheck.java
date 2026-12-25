package tactcraft.mod.computer;

import java.util.List;
import java.util.Optional;
import tactcraft.emulator.IoPort;
import tactcraft.emulator.VideoCard;
import tactcraft.mod.Registry;

/** Decides whether an assembled computer starts, and what it is made of. */
public final class HardwareCheck {
    /** Why a computer does not start. Some faults leave enough alive to beep. */
    public enum Fault {
        NO_PSU(false), NO_POWER(false), OVERLOAD(false), OVERHEATED(false), NO_BOARD(false), NO_CPU(false), NO_BIOS(false),
        NO_RAM(true), NO_VIDEO(true), TWO_VIDEO(true);

        private final boolean beeps;

        Fault(boolean beeps) {
            this.beeps = beeps;
        }

        public boolean beeps() { return beeps; }

        public String translationKey() {
            return "fault.tactcraft." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    private HardwareCheck() { }

    /** @param mains whether the outlet has voltage */
    public static Optional<Fault> check(CaseInventory parts, boolean mains) {
        int videoCards = parts.count(Registry.CARD_MDA.get()) + parts.count(Registry.CARD_CGA.get());
        Fault fault = null;
        if (parts.count(Registry.PSU_XT_63W.get()) + parts.count(Registry.PSU_XT_130W.get()) == 0) {
            fault = Fault.NO_PSU;
        } else if (!mains) {
            fault = Fault.NO_POWER;
        } else if (parts.peakLoad() > parts.capacity()) {
            fault = Fault.OVERLOAD;
        } else if (parts.count(Registry.MOTHERBOARD_XT.get()) == 0) {
            fault = Fault.NO_BOARD;
        } else if (parts.count(Registry.CPU_8086.get()) == 0) {
            fault = Fault.NO_CPU;
        } else if (parts.count(Registry.BIOS_CHIP.get()) == 0) {
            fault = Fault.NO_BIOS;
        } else if (ramKib(parts) == 0) {
            fault = Fault.NO_RAM;
        } else if (videoCards == 0) {
            fault = Fault.NO_VIDEO;
        } else if (videoCards > 1) {
            fault = Fault.TWO_VIDEO;
        }
        return Optional.ofNullable(fault);
    }

    /** Memory above 640 KB has no address on an XT and is ignored. */
    public static int ramKib(CaseInventory parts) {
        return Math.min(640, 64 * parts.count(Registry.RAM_64K.get()) + 256 * parts.count(Registry.RAM_256K.get()));
    }

    public static VideoCard video(CaseInventory parts) {
        return parts.count(Registry.CARD_MDA.get()) > 0 ? VideoCard.MDA : VideoCard.CGA;
    }

    /** The COM ports that the fitted cards make. Their jumpers are set in the usual order. */
    public static List<IoPort> serialPorts(CaseInventory parts) {
        return List.of(IoPort.COM1, IoPort.COM2, IoPort.COM3, IoPort.COM4)
                .subList(0, Math.min(4, parts.count(Registry.CARD_SERIAL.get())));
    }

    /** Addresses of printer cards, in the order of their numbers. */
    public static final List<IoPort> PARALLEL = List.of(IoPort.LPT_FIRST, IoPort.LPT_SECOND);

    /** Addresses of network cards, in the order of their slots. */
    public static final List<IoPort> NETWORK = List.of(IoPort.NET_FIRST, IoPort.NET_SECOND);

    public static List<IoPort> networkPorts(CaseInventory parts) {
        return NETWORK.subList(0, Math.min(NETWORK.size(), parts.count(Registry.CARD_NE1000.get())));
    }

    /** All ports that the machine gets. */
    public static List<IoPort> ports(CaseInventory parts) {
        List<IoPort> ports = new java.util.ArrayList<>(serialPorts(parts));
        ports.addAll(PARALLEL.subList(0, Math.min(PARALLEL.size(), parts.count(Registry.CARD_PARALLEL.get()))));
        ports.addAll(networkPorts(parts));
        return ports;
    }

    public static boolean hasVideoCard(CaseInventory parts) {
        return parts.count(Registry.CARD_MDA.get()) + parts.count(Registry.CARD_CGA.get()) > 0;
    }

    /** Drives need a controller card to be seen. */
    public static boolean hasFloppyController(CaseInventory parts) {
        return parts.count(Registry.CARD_FLOPPY_XT.get()) > 0;
    }

    public static boolean hasHardDiskController(CaseInventory parts) {
        return parts.count(Registry.CARD_MFM_XT.get()) > 0;
    }
}
