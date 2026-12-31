package tactcraft.mod.computer;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.world.item.ItemStack;
import tactcraft.emulator.FloppyType;
import tactcraft.emulator.IoPort;
import tactcraft.emulator.VideoCard;
import tactcraft.mod.Registry;
import tactcraft.mod.block.CaseBack;
import tactcraft.mod.block.CaseBack.Card;
import tactcraft.mod.computer.Connector.Kind;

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
        long videoCards = cards(parts).filter(Card::isVideo).count();
        Fault fault = null;
        if (parts.capacity() == 0) {
            fault = Fault.NO_PSU;
        } else if (!mains) {
            fault = Fault.NO_POWER;
        } else if (parts.peakLoad() > parts.capacity()) {
            fault = Fault.OVERLOAD;
        } else if (!parts.has(Kind.BOARD)) {
            fault = Fault.NO_BOARD;
        } else if (!parts.has(Kind.CPU)) {
            fault = Fault.NO_CPU;
        } else if (!parts.has(Kind.BIOS)) {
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

    /** Memory for which the processor has no address is ignored. */
    public static int ramKib(CaseInventory parts) {
        int kib = 64 * parts.count(Registry.RAM_64K.get()) + 256 * parts.count(Registry.RAM_256K.get())
                + 256 * parts.count(Registry.RAM_SIPP_256K.get()) + 1024 * parts.count(Registry.RAM_SIPP_1MB.get())
                + 1024 * parts.count(Registry.RAM_SIMM_1MB.get()) + 4096 * parts.count(Registry.RAM_SIMM_4MB.get());
        return Math.min(parts.type().maxRamKib, kib);
    }

    /** All cards in the order of their slots, without the empty ones. */
    private static Stream<Card> cards(CaseInventory parts) {
        return IntStream.range(0, CaseBack.CARDS).mapToObj(i -> Card.of(parts.getStackInSlot(CaseInventory.cardSlot(i))))
                .filter(card -> card != Card.NONE);
    }

    public static VideoCard video(CaseInventory parts) {
        return cards(parts).filter(Card::isVideo).findFirst().map(Card::signal).orElse(VideoCard.CGA);
    }

    /** What kind of floppies a drive takes, or null when this is no drive. */
    public static FloppyType driveType(ItemStack drive) {
        return drive.is(Registry.FLOPPY_DRIVE_360K.get()) ? FloppyType.F360K : drive.is(Registry.FLOPPY_DRIVE_1200K.get()) ? FloppyType.F1200K
                : drive.is(Registry.FLOPPY_DRIVE_720K.get()) ? FloppyType.F720K
                : drive.is(Registry.FLOPPY_DRIVE_1440K.get()) ? FloppyType.F1440K : null;
    }

    /** The COM ports that the fitted cards make. Their jumpers are set in the usual order. */
    public static List<IoPort> serialPorts(CaseInventory parts) {
        List<IoPort> ports = new ArrayList<>(first(IoPort.SERIAL.subList(0, 4), parts, card -> card.isSerial() && card != Card.MULTI_SERIAL));
        long several = cards(parts).filter(card -> card == Card.MULTI_SERIAL).count();
        ports.addAll(IoPort.SERIAL.subList(4, (int) Math.min(IoPort.SERIAL.size(), 4 + several * CaseBack.SOCKETS)));
        return ports;
    }

    private static List<IoPort> first(List<IoPort> addresses, CaseInventory parts, Predicate<Card> kind) {
        return addresses.subList(0, (int) Math.min(addresses.size(), cards(parts).filter(kind).count()));
    }

    /** Addresses of printer cards, in the order of their numbers. */
    public static final List<IoPort> PARALLEL = List.of(IoPort.LPT_FIRST, IoPort.LPT_SECOND);

    /** The address of a network card, in the order of their slots; null for a card too many, or for another one. */
    public static IoPort networkPort(IntFunction<Card> cards, int position) {
        int before = (int) IntStream.range(0, position).filter(i -> cards.apply(i).isNetwork()).count();
        Card card = cards.apply(position);
        return !card.isNetwork() || before > 1 ? null : card == Card.ETHERNET ? before == 0 ? IoPort.NET_FIRST : IoPort.NET_SECOND
                : before == 0 ? IoPort.NET_FIRST_16 : IoPort.NET_SECOND_16;
    }

    public static List<IoPort> networkPorts(CaseInventory parts) {
        IntFunction<Card> cards = i -> Card.of(parts.getStackInSlot(CaseInventory.cardSlot(i)));
        return IntStream.range(0, CaseBack.CARDS).mapToObj(i -> networkPort(cards, i)).filter(Objects::nonNull).toList();
    }

    /** All ports that the machine gets. */
    public static List<IoPort> ports(CaseInventory parts) {
        List<IoPort> ports = new ArrayList<>(serialPorts(parts));
        ports.addAll(first(PARALLEL, parts, card -> card == Card.PARALLEL));
        ports.addAll(networkPorts(parts));
        if (has(parts, Card.READER)) {
            ports.add(IoPort.CARD_READER);
        }
        if (hasStreamer(parts)) {
            ports.add(IoPort.TAPE);
        }
        if (has(parts, Card.SOUND)) {
            // Whoever fits the card sets its jumper to an interrupt that nothing else uses, if there is one.
            ports.add(IoPort.SOUND.stream().filter(sound -> ports.stream().noneMatch(port -> port.irq() == sound.irq())).findFirst().orElse(IoPort.SOUND_IRQ7));
        }
        return ports;
    }

    public static boolean hasVideoCard(CaseInventory parts) { return cards(parts).anyMatch(Card::isVideo); }

    /** Drives need a controller card to be seen. The one of an XT is too slow for the drives of an AT, which has a single card for all. */
    public static boolean hasFloppyController(CaseInventory parts) {
        return switch (parts.type()) {
            case XT -> has(parts, Card.FLOPPY);
            case AT -> has(parts, Card.DISK_AT);
            case TOWER -> has(parts, Card.DISK_AT) || has(parts, Card.IDE);
            case SERVER -> has(parts, Card.DISK_AT) || has(parts, Card.IDE) || has(parts, Card.SCSI);
        };
    }

    public static boolean hasHardDiskController(CaseInventory parts) {
        return has(parts, switch (parts.type()) {
            case XT -> Card.DISK;
            case AT -> Card.DISK_AT;
            case TOWER -> Card.IDE;
            case SERVER -> Card.SCSI;
        });
    }

    /** A streamer that is connected. */
    static boolean hasStreamer(CaseInventory parts) { return parts.has(Kind.TAPE) && has(parts, Card.SCSI); }

    static boolean hasCardReader(CaseInventory parts) { return has(parts, Card.READER); }

    private static boolean has(CaseInventory parts, Card card) { return cards(parts).anyMatch(c -> c == card); }
}
