package tactcraft.mod.block;

import net.minecraft.world.phys.Vec3;

/** One monitor, keyboard and mouse for several computers: a box of its own, or the one in a rack. */
public interface ScreenSwitch extends PeripheralHost {
    /** The computer that the people see now, or null. */
    PcCaseBlockEntity selectedComputer();

    /** Where the cord of a device goes in, from the corner of the block. */
    Vec3 socket(PeripheralBlockEntity.Port port);
}
