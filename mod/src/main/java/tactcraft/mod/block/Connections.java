package tactcraft.mod.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

/** Finds the ends of cables. Works on both sides. */
public final class Connections {
    private static final int RANGE = 4;

    private Connections() { }

    /** Position of the case that a monitor or keyboard is connected to, or null. */
    public static BlockPos findCase(BlockGetter level, BlockPos peripheral) {
        BlockPos pos = level.getBlockEntity(peripheral) instanceof PeripheralBlockEntity device ? device.computerPos() : null;
        return pos != null && level.getBlockState(pos).getBlock() instanceof PcCaseBlock ? pos : null;
    }

    /**
     * The device at a port of a case, or null. For the client, which has to search the surroundings: only the
     * server's case knows its devices.
     */
    public static PeripheralBlockEntity search(Level level, BlockPos pcCase, PeripheralBlockEntity.Port port) {
        for (BlockPos pos : BlockPos.betweenClosed(pcCase.offset(-RANGE, -RANGE, -RANGE), pcCase.offset(RANGE, RANGE, RANGE))) {
            if (level.getBlockState(pos).hasBlockEntity() && level.getBlockEntity(pos) instanceof PeripheralBlockEntity device
                    && device.port() == port && pcCase.equals(device.computerPos())) {
                return device;
            }
        }
        return null;
    }
}
