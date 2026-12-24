package tactcraft.mod.block;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A block whose front faces whoever placed it. */
public abstract class FacingBlock extends HorizontalDirectionalBlock {
    protected FacingBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    /** A place in the model that faces north, given in pixels, as blocks from the corner of a block that faces elsewhere. */
    public static Vec3 turned(Direction facing, Vec3 pixels) {
        double x = pixels.x / 16, y = pixels.y / 16, z = pixels.z / 16;
        return switch (facing) {
            case EAST -> new Vec3(1 - z, y, x);
            case SOUTH -> new Vec3(1 - x, y, 1 - z);
            case WEST -> new Vec3(z, y, 1 - x);
            default -> new Vec3(x, y, z);
        };
    }

    /** One shape per horizontal direction (by 2D index), from the box of a model that faces north. */
    protected static VoxelShape[] shapes(double x1, double y1, double z1, double x2, double y2, double z2) {
        VoxelShape[] shapes = new VoxelShape[4];
        for (Direction d : Direction.Plane.HORIZONTAL) {
            shapes[d.get2DDataValue()] = switch (d) {
                case EAST -> Block.box(16 - z2, y1, x1, 16 - z1, y2, x2);
                case SOUTH -> Block.box(16 - x2, y1, 16 - z2, 16 - x1, y2, 16 - z1);
                case WEST -> Block.box(z1, y1, 16 - x2, z2, y2, 16 - x1);
                default -> Block.box(x1, y1, z1, x2, y2, z2);
            };
        }
        return shapes;
    }
}
