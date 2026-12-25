package tactcraft.mod.block;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import tactcraft.mod.Registry;
import tactcraft.mod.mobile.DishBlock;
import tactcraft.mod.mobile.MastLightBlock;

/** A lattice mast. More sections, an antenna and its cable go to the top from wherever the mast is clicked. */
public final class MastBlock extends Block {
    enum Part implements StringRepresentable {
        BASE, SECTION, TOP;

        @Override
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    private static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
    private static final VoxelShape SHAPE = Block.box(4, 0, 4, 12, 16, 12), BASE_SHAPE = Block.box(1.8, 0, 1.8, 14.2, 16, 14.2);

    public MastBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(PART, Part.BASE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(PART); }

    private BlockState fitted(LevelAccessor level, BlockPos pos) {
        Part part = !(level.getBlockState(pos.below()).getBlock() instanceof MastBlock) ? Part.BASE
                : level.getBlockState(pos.above()).getBlock() instanceof MastBlock ? Part.SECTION : Part.TOP;
        return defaultBlockState().setValue(PART, part);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) { return fitted(context.getLevel(), context.getClickedPos()); }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level,
                                     BlockPos pos, BlockPos neighbourPos) {
        return direction.getAxis().isVertical() ? fitted(level, pos) : state;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(PART) == Part.BASE ? BASE_SHAPE : SHAPE;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        boolean coax = stack.is(Registry.COAX_CABLE.get());
        if (!coax && !(stack.getItem() instanceof BlockItem block
                && (block.getBlock() instanceof MastBlock || block.getBlock() instanceof AntennaBlock
                || block.getBlock() instanceof DishBlock || block.getBlock() instanceof MastLightBlock))) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        BlockPos top = pos;
        while (level.getBlockState(top).getBlock() instanceof MastBlock) {
            top = top.above();
        }
        if (stack.is(Registry.MAST_LIGHT.asItem()) && level.getBlockState(top).getBlock() instanceof AntennaBlock) {
            top = top.above();  // the lamp goes above everything
        }
        if (!coax) {
            BlockPlaceContext here = new BlockPlaceContext(new UseOnContext(player, hand, hit));
            InteractionResult result = ((BlockItem) stack.getItem()).place(BlockPlaceContext.at(here, top, Direction.UP));
            return result.consumesAction() ? ItemInteractionResult.sidedSuccess(level.isClientSide) : ItemInteractionResult.FAIL;
        }
        if (!(level.getBlockState(top).getBlock() instanceof AntennaBlock)) {
            return ItemInteractionResult.FAIL;
        }
        if (!level.isClientSide) {
            Cables.useCoax(player, stack, top);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }
}
