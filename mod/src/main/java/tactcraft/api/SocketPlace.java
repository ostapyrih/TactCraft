package tactcraft.api;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.block.FacingBlock;

/**
 * Where a socket is on a block whose model faces north, in pixels as Blockbench shows them. It turns with the horizontal
 * {@code facing} of the block, if it has one.
 *
 * @param out where the cable leaves, horizontal
 */
public record SocketPlace(double x, double y, double z, Direction out) {
    public SocketPlace {
        if (out.getAxis().isVertical()) {
            throw new IllegalArgumentException("sockets are on the sides");
        }
    }

    /** On the back of the block. */
    public static SocketPlace back(double x, double y) { return new SocketPlace(x, y, 16, Direction.SOUTH); }

    private static Direction facing(BlockState state) {
        return state.hasProperty(BlockStateProperties.HORIZONTAL_FACING) ? state.getValue(BlockStateProperties.HORIZONTAL_FACING) : Direction.NORTH;
    }

    /** In blocks from the corner of the block. */
    public Vec3 at(BlockState state) { return FacingBlock.turned(facing(state), new Vec3(x, y, z)); }

    public Direction out(BlockState state) {
        return Direction.from2DDataValue(out.get2DDataValue() + facing(state).get2DDataValue() - Direction.NORTH.get2DDataValue());
    }
}
