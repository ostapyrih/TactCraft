package tactcraft.mod.mobile;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The red lamp that warns aircraft of a mast. */
public final class MastLightBlock extends Block {
    private static final VoxelShape SHAPE = Block.box(5, 0, 5, 11, 6, 11);

    public MastLightBlock(Properties properties) { super(properties); }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }
}
