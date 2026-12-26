package tactcraft.mod.computer;

import java.io.IOException;
import net.minecraft.world.item.ItemStack;
import tactcraft.emulator.Disk;
import tactcraft.emulator.Machine;
import tactcraft.emulator.RunningComputer;

/**
 * Changes the floppy or card in one drive of a running computer. A medium that has just come out of another computer may
 * still be open there for a moment, so it is tried again until the other one has closed it.
 */
public final class MediumSlot {
    /** Two seconds. After that somebody has a copy of it in use. */
    private static final int TRIES = 40;

    /** Puts a disk in, or null for none, and returns the one before. */
    public interface Drive {
        Disk insert(Machine machine, Disk disk);
    }

    private final Drive drive;
    /** Counts the changes, so that an old medium does not come back. Written on the server thread. */
    private volatile int changes;

    public MediumSlot(Drive drive) { this.drive = drive; }

    /** @param medium an item that {@link DiskStore#identify} knows, or an empty stack */
    public void put(RunningComputer computer, ItemStack medium) {
        int change = changes + 1;
        changes = change;
        ItemStack copy = medium.copy();
        DiskStore disks = ComputerManager.get().disks();
        computer.submit(machine -> {
            DiskStore.close(drive.insert(machine, null));
            open(computer, machine, disks, copy, change, TRIES);
        });
    }

    private void open(RunningComputer computer, Machine machine, DiskStore disks, ItemStack medium, int change, int tries) throws IOException {
        if (change != changes || medium.isEmpty()) {
            return;
        }
        if (tries > 0 && disks.isOpen(medium)) {
            computer.submit(next -> open(computer, next, disks, medium, change, tries - 1));
        } else {
            drive.insert(machine, disks.open(medium));
        }
    }
}
