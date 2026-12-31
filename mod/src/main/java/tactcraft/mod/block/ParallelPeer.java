package tactcraft.mod.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import tactcraft.emulator.ParallelDevice;

/** What the cable of a printer port leads to. */
public interface ParallelPeer {
    /** Of the block entity. */
    BlockPos getBlockPos();

    Level getLevel();

    ParallelEnd parallelEnd();

    ParallelDevice link();

    /** Null when there is no socket now. In pixels of a model that faces north. */
    Vec3 parallelSocket();

    /** Printers have the wide plug of Centronics. */
    default boolean isPrinter() { return false; }
}
