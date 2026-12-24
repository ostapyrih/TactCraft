package tactcraft.mod.block;

import java.util.ArrayList;
import java.util.List;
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

    /** The monitors that show the picture of this case and are plugged into its outlet. */
    public static List<BlockPos> monitors(BlockGetter level, BlockPos pcCase) {
        List<BlockPos> found = new ArrayList<>();
        for (Direction direction : ORDER) {
            BlockPos pos = pcCase.relative(direction);
            if (level.getBlockState(pos).getBlock() instanceof MonitorBlock && pcCase.equals(findCase(level, pos))) {
                found.add(pos);
            }
        }
        return found;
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
