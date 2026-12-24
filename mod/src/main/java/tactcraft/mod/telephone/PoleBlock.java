package tactcraft.mod.telephone;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A section of a wooden pole. More sections and the crossarm go to the top from wherever the pole is clicked. */
public final class PoleBlock extends Block {
    static final VoxelShape SHAPE = Block.box(6, 0, 6, 10, 16, 10);

    public PoleBlock(Properties properties) { super(properties); }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }

    private static boolean isPole(Block block) {
        return block instanceof PoleBlock || block instanceof WirePointBlock point && point.kind() == WirePointBlock.Kind.POLE;
    }

    static boolean isPole(ItemStack stack) { return stack.getItem() instanceof BlockItem item && isPole(item.getBlock()); }

    static ItemInteractionResult extend(ItemStack stack, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        BlockPos top = pos;
        while (isPole(level.getBlockState(top).getBlock())) {
            top = top.above();
        }
        BlockPlaceContext here = new BlockPlaceContext(new UseOnContext(player, hand, hit));
        return ((BlockItem) stack.getItem()).place(BlockPlaceContext.at(here, top, Direction.UP)).consumesAction()
                ? ItemInteractionResult.sidedSuccess(level.isClientSide) : ItemInteractionResult.FAIL;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        return isPole(stack) ? extend(stack, level, pos, player, hand, hit) : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }
}
