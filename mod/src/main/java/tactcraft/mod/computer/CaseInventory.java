package tactcraft.mod.computer;

import java.util.stream.IntStream;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;
import tactcraft.emulator.Activity;
import tactcraft.emulator.FloppyType;
import tactcraft.mod.computer.Connector.Kind;
import tactcraft.mod.Registry;

/** What is inside a case: one item per connector, then the floppies in the drives. */
public class CaseInventory extends ItemStackHandler {
    public static final int DRIVES = 2;
    /** First slot that holds a floppy; the drive for it is at {@link #FIRST_DRIVE} plus the same index. */
    public static final int FIRST_FLOPPY = CaseType.PLACES.size();
    public static final int FIRST_DRIVE = CaseType.PLACES.indexOf(Kind.FLOPPY_DRIVE);
    public static final int BOARD = 0, CPU = 1, BIOS = 2, HARD_DISK = CaseType.PLACES.indexOf(Kind.HARD_DISK),
            SUPPLY = CaseType.PLACES.indexOf(Kind.SUPPLY);
    private static final int FIRST_CARD = CaseType.PLACES.indexOf(Kind.CARD), CARDS_IN_ROW = 5;
    /** Added after the first release, hence behind the floppies: old worlds keep their slots. */
    public static final int FAN = FIRST_FLOPPY + DRIVES, UPS = FAN + 1;
    /** Three more card slots, since 0.4: an XT has eight. */
    public static final int MORE_CARDS = UPS + 1;
    /** What is in the slot of a memory card reader, since 0.12. It is not for the window: one puts it in from behind. */
    public static final int MEMORY_CARD = MORE_CARDS + 3;
    /** The second disk of a server, since 0.16. */
    public static final int HARD_DISK_2 = MEMORY_CARD + 1;
    /** The streamer of a server and the cassette in it, since 0.17. The cassette goes in at the front. */
    public static final int TAPE_DRIVE = HARD_DISK_2 + 1, TAPE = TAPE_DRIVE + 1, SIZE = TAPE + 1;
    private static final int LAST_ON_BOARD = CaseType.PLACES.lastIndexOf(Kind.CARD);

    /** Drives whose floppy sticks out: it is still in this inventory, but the machine cannot read it. */
    private final boolean[] ejected = new boolean[DRIVES];

    private final CaseType type;

    public CaseInventory(CaseType type) {
        super(SIZE);
        this.type = type;
    }

    public CaseType type() { return type; }

    /** Not for the slots of floppies, the memory card and the cassette. */
    static Kind kind(int slot) {
        return slot == TAPE_DRIVE ? Kind.TAPE : slot == FAN ? Kind.FAN : slot == UPS ? Kind.UPS : slot == HARD_DISK_2 ? Kind.HARD_DISK : slot >= MORE_CARDS ? Kind.CARD : CaseType.PLACES.get(slot);
    }

    /** Which of the eight cards is in a slot, or -1. */
    public static int cardPosition(int slot) {
        return slot >= MEMORY_CARD ? -1 : slot >= MORE_CARDS ? slot - MORE_CARDS + CARDS_IN_ROW : slot >= FIRST_CARD && slot < FIRST_CARD + CARDS_IN_ROW ? slot - FIRST_CARD : -1;
    }

    /** The inventory slot of a card. Three were added later, so they are not in one row. */
    public static int cardSlot(int position) { return position < CARDS_IN_ROW ? FIRST_CARD + position : MORE_CARDS + position - CARDS_IN_ROW; }

    public static boolean isFloppy(int slot) { return slot >= FIRST_FLOPPY && slot < FAN; }

    public boolean isEjected(int drive) { return ejected[drive]; }

    /** Makes the floppy stick out. */
    public void eject(int drive) {
        if (!getStackInSlot(FIRST_FLOPPY + drive).isEmpty() && !ejected[drive]) {
            ejected[drive] = true;
            onContentsChanged(FIRST_FLOPPY + drive);
        }
    }

    /** The floppy that a drive can read, or an empty stack. */
    public ItemStack readableFloppy(int drive) {
        return ejected[drive] ? ItemStack.EMPTY : getStackInSlot(FIRST_FLOPPY + drive);
    }

    @Override
    public void setStackInSlot(int slot, ItemStack stack) {
        if (isFloppy(slot)) {
            ejected[slot - FIRST_FLOPPY] = false;
        }
        super.setStackInSlot(slot, stack);
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        if (isFloppy(slot) && !simulate && getStackInSlot(slot).isEmpty()) {
            ejected[slot - FIRST_FLOPPY] = false;
        }
        return super.insertItem(slot, stack, simulate);
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider registries) {
        CompoundTag tag = super.serializeNBT(registries);
        for (int i = 0; i < DRIVES; i++) {
            tag.putBoolean("ejected" + i, ejected[i]);
        }
        return tag;
    }

    /** What fits into a slot that is not for floppies. */
    public Connector connector(int slot) { return type.connector(slot); }

    @Override
    public void deserializeNBT(HolderLookup.Provider registries, CompoundTag tag) {
        CompoundTag parts = tag.copy();
        parts.remove("Size");  // an old one would shrink this inventory
        super.deserializeNBT(registries, parts);
        for (int i = 0; i < DRIVES; i++) {
            ejected[i] = tag.getBoolean("ejected" + i);
        }
    }

    private static boolean isOnBoard(int slot) { return slot >= 1 && slot <= LAST_ON_BOARD || slot >= MORE_CARDS && slot < MEMORY_CARD; }

    @Override
    public int getSlotLimit(int slot) { return 1; }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        if (isFloppy(slot)) {
            FloppyType drive = HardwareCheck.driveType(getStackInSlot(slot - FIRST_FLOPPY + FIRST_DRIVE));
            return drive != null && stack.getItem() instanceof FloppyItem floppy && drive.reads(floppy.type());
        }
        if (slot == MEMORY_CARD) {
            return stack.getItem() instanceof MemoryCardItem && HardwareCheck.hasCardReader(this);
        }
        if (slot == TAPE) {
            return stack.is(Registry.TAPE_CASSETTE.get()) && !getStackInSlot(TAPE_DRIVE).isEmpty();
        }
        if (slot == TAPE_DRIVE && !type.hasTapeBay()) {
            return false;
        }
        if (slot == HARD_DISK_2 && type.hardDisks() < 2) {
            return false;
        }
        return stack.getItem() instanceof PartItem part && connector(slot).takes(part.connector())
                && (!isOnBoard(slot) || !getStackInSlot(0).isEmpty());
    }

    /** Whether nothing else is attached to the part in this slot. */
    public boolean canRemove(int slot) {
        if (slot == 0) {
            return IntStream.range(0, SIZE).filter(CaseInventory::isOnBoard).allMatch(i -> getStackInSlot(i).isEmpty());
        }
        if (slot >= FIRST_DRIVE && slot < FIRST_DRIVE + DRIVES) {
            return getStackInSlot(slot - FIRST_DRIVE + FIRST_FLOPPY).isEmpty();
        }
        if (slot == TAPE_DRIVE) {
            return getStackInSlot(TAPE).isEmpty();
        }
        return !getStackInSlot(slot).is(Registry.CARD_MEMORY_READER.get()) || getStackInSlot(MEMORY_CARD).isEmpty();
    }

    /** The most all parts together can take from the power supply, W. */
    public double peakLoad() {
        return IntStream.range(0, SIZE).mapToObj(this::part).filter(java.util.Objects::nonNull)
                .mapToDouble(part -> part.use().peak()).sum();
    }

    /**
     * What all parts take now, W.
     *
     * @param driveNumbers for each floppy bay the number of its drive in the machine, or -1
     * @param spinningUp whether hard disks are still reaching their speed
     */
    public double load(Activity activity, int[] driveNumbers, boolean spinningUp) {
        double watts = 0;
        for (int slot = 0; slot < SIZE; slot++) {
            PartItem part = part(slot);
            if (part == null) {
                continue;
            }
            watts += switch (part.connector().kind) {
                case CPU, MEMORY -> part.use().at(activity.cpu());
                case FLOPPY_DRIVE -> {
                    int drive = driveNumbers[slot - FIRST_DRIVE];
                    yield part.use().at(drive >= 0 && activity.floppyMotor(drive) ? 1 : 0);
                }
                case HARD_DISK -> spinningUp ? part.use().start() : part.use().at(activity.hardDisk() ? 1 : 0);
                default -> part.use().idle();
            };
        }
        return watts;
    }

    /** What the power supply can give, W; 0 without one. */
    public double capacity() {
        PartItem supply = part(SUPPLY);
        return supply == null ? 0 : supply.supplies();
    }

    public boolean has(Kind kind) {
        return IntStream.range(0, SIZE).mapToObj(this::part).anyMatch(part -> part != null && part.connector().kind == kind);
    }

    private PartItem part(int slot) { return getStackInSlot(slot).getItem() instanceof PartItem part ? part : null; }

    public int count(net.minecraft.world.item.Item item) {
        return (int) IntStream.range(0, SIZE).filter(i -> getStackInSlot(i).is(item)).count();
    }
}
