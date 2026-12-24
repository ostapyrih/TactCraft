package tactcraft.mod.computer;

import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;
import tactcraft.emulator.Activity;

/** What is inside an XT case: one item per connector, then the floppies in the drives. */
public class CaseInventory extends ItemStackHandler {
    public static final List<Connector> SLOTS = List.of(
            Connector.BOARD_XT, Connector.CPU_DIP40, Connector.BIOS_DIP28,
            Connector.RAM_DIP, Connector.RAM_DIP, Connector.RAM_DIP, Connector.RAM_DIP,
            Connector.ISA_8, Connector.ISA_8, Connector.ISA_8, Connector.ISA_8, Connector.ISA_8,
            Connector.BAY_FLOPPY_525, Connector.BAY_FLOPPY_525, Connector.BAY_MFM, Connector.PSU_XT);
    public static final int DRIVES = 2;
    /** First slot that holds a floppy; the drive for it is at {@link #FIRST_DRIVE} plus the same index. */
    public static final int FIRST_FLOPPY = SLOTS.size();
    public static final int FIRST_DRIVE = SLOTS.indexOf(Connector.BAY_FLOPPY_525);
    /** Added after the first release, hence behind the floppies: old worlds keep their slots. */
    public static final int FAN = FIRST_FLOPPY + DRIVES, UPS = FAN + 1;
    /** Three more card slots, since 0.4: an XT has eight. */
    public static final int MORE_CARDS = UPS + 1, SIZE = MORE_CARDS + 3;
    private static final int LAST_ON_BOARD = SLOTS.lastIndexOf(Connector.ISA_8);

    /** Drives whose floppy sticks out: it is still in this inventory, but the machine cannot read it. */
    private final boolean[] ejected = new boolean[DRIVES];

    public CaseInventory() {
        super(SIZE);
    }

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
    public static Connector connector(int slot) {
        return slot == FAN ? Connector.FAN : slot == UPS ? Connector.UPS
                : slot >= MORE_CARDS ? Connector.ISA_8 : SLOTS.get(slot);
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider registries, CompoundTag tag) {
        CompoundTag parts = tag.copy();
        parts.remove("Size");  // an old one would shrink this inventory
        super.deserializeNBT(registries, parts);
        for (int i = 0; i < DRIVES; i++) {
            ejected[i] = tag.getBoolean("ejected" + i);
        }
    }

    private static boolean isOnBoard(int slot) { return slot >= 1 && slot <= LAST_ON_BOARD || slot >= MORE_CARDS; }

    @Override
    public int getSlotLimit(int slot) { return 1; }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        if (isFloppy(slot)) {
            return stack.getItem() instanceof FloppyItem && !getStackInSlot(slot - FIRST_FLOPPY + FIRST_DRIVE).isEmpty();
        }
        return stack.getItem() instanceof PartItem part && part.connector() == connector(slot)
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
        return true;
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
            watts += switch (part.connector()) {
                case CPU_DIP40, RAM_DIP -> part.use().at(activity.cpu());
                case BAY_FLOPPY_525 -> {
                    int drive = driveNumbers[slot - FIRST_DRIVE];
                    yield part.use().at(drive >= 0 && activity.floppyMotor(drive) ? 1 : 0);
                }
                case BAY_MFM -> spinningUp ? part.use().start() : part.use().at(activity.hardDisk() ? 1 : 0);
                default -> part.use().idle();
            };
        }
        return watts;
    }

    /** What the power supply can give, W; 0 without one. */
    public double capacity() {
        PartItem supply = part(SLOTS.indexOf(Connector.PSU_XT));
        return supply == null ? 0 : supply.supplies();
    }

    public boolean has(Connector connector) {
        return IntStream.range(0, SIZE).mapToObj(this::part).anyMatch(part -> part != null && part.connector() == connector);
    }

    private PartItem part(int slot) { return getStackInSlot(slot).getItem() instanceof PartItem part ? part : null; }

    public int count(net.minecraft.world.item.Item item) {
        return (int) IntStream.range(0, SIZE).filter(i -> getStackInSlot(i).is(item)).count();
    }
}
