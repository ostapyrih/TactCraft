package tactcraft.mod.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;

/** Which case a peripheral belongs to: the first one it touches. */
public final class Connections {
    private static final Direction[] ORDER = {
            Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.UP};

    private Connections() { }

    /** Position of the case next to a monitor or keyboard, or null. */
    public static BlockPos findCase(BlockGetter level, BlockPos peripheral) {
        for (Direction direction : ORDER) {
            BlockPos pos = peripheral.relative(direction);
            if (level.getBlockState(pos).getBlock() instanceof PcCaseBlock) {
                return pos;
            }
        }
        return null;
    }

    public static boolean hasKeyboard(BlockGetter level, BlockPos pcCase) {
        for (Direction direction : ORDER) {
            BlockPos pos = pcCase.relative(direction);
            if (level.getBlockState(pos).getBlock() instanceof KeyboardBlock && pcCase.equals(findCase(level, pos))) {
                return true;
            }
        }
        return false;
    }
}
