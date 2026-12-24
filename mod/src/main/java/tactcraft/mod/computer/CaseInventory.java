package tactcraft.mod.computer;

import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;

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
    public static final int SIZE = FIRST_FLOPPY + DRIVES;
    private static final int LAST_ON_BOARD = SLOTS.lastIndexOf(Connector.ISA_8);

    public CaseInventory() {
        super(SIZE);
    }

    public static boolean isFloppy(int slot) { return slot >= FIRST_FLOPPY; }

    private static boolean isOnBoard(int slot) { return slot >= 1 && slot <= LAST_ON_BOARD; }

    @Override
    public int getSlotLimit(int slot) { return 1; }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        if (isFloppy(slot)) {
            return stack.getItem() instanceof FloppyItem && !getStackInSlot(slot - FIRST_FLOPPY + FIRST_DRIVE).isEmpty();
        }
        return stack.getItem() instanceof PartItem part && part.connector() == SLOTS.get(slot)
                && (!isOnBoard(slot) || !getStackInSlot(0).isEmpty());
    }

    /** Whether nothing else is attached to the part in this slot. */
    public boolean canRemove(int slot) {
        if (slot == 0) {
            return IntStream.rangeClosed(1, LAST_ON_BOARD).allMatch(i -> getStackInSlot(i).isEmpty());
        }
        if (slot >= FIRST_DRIVE && slot < FIRST_DRIVE + DRIVES) {
            return getStackInSlot(slot - FIRST_DRIVE + FIRST_FLOPPY).isEmpty();
        }
        return true;
    }

    /** What all parts take from the power supply, W. */
    public double load() { return watts(false); }

    /** What the power supply can give, W; 0 without one. */
    public double capacity() { return watts(true); }

    private double watts(boolean supplies) {
        return IntStream.range(0, FIRST_FLOPPY)
                .filter(i -> supplies == (SLOTS.get(i) == Connector.PSU_XT))
                .mapToDouble(i -> getStackInSlot(i).getItem() instanceof PartItem part ? part.watts() : 0).sum();
    }

    public int count(net.minecraft.world.item.Item item) {
        return (int) IntStream.range(0, SIZE).filter(i -> getStackInSlot(i).is(item)).count();
    }
}
