package tactcraft.api;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.block.FacingBlock;

/**
 * Only for a block whose own model shows the socket: where it is there. Without a place the mod puts a socket on the back of the
 * block and draws it. The model faces north, and this is in pixels as Blockbench shows them. It turns with the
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

    /** Where the front of a block is; north when it has none, or when it looks up or down. */
    public static Direction facing(BlockState state) {
        Direction facing = state.hasProperty(BlockStateProperties.HORIZONTAL_FACING) ? state.getValue(BlockStateProperties.HORIZONTAL_FACING)
                : state.hasProperty(BlockStateProperties.FACING) ? state.getValue(BlockStateProperties.FACING) : Direction.NORTH;
        return facing.getAxis().isVertical() ? Direction.NORTH : facing;
    }

    /** In blocks from the corner of the block. */
    public Vec3 at(BlockState state) { return FacingBlock.turned(facing(state), new Vec3(x, y, z)); }

    public Direction out(BlockState state) {
        return Direction.from2DDataValue(out.get2DDataValue() + facing(state).get2DDataValue() - Direction.NORTH.get2DDataValue());
    }
}
