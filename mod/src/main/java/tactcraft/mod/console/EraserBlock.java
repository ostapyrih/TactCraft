package tactcraft.mod.console;

import com.mojang.serialization.MapCodec;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import tactcraft.mod.Registry;
import tactcraft.mod.block.FacingBlock;

/** A box with an ultraviolet lamp that erases chips. {@link EraserBlockEntity} does the work. */
public final class EraserBlock extends FacingBlock implements EntityBlock {
    enum Look implements StringRepresentable {
        CLOSED, OPEN, ON;

        @Override
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    static final EnumProperty<Look> LOOK = EnumProperty.create("look", Look.class);
    private static final VoxelShape[] SHAPES = shapes(2, 0, 2, 14, 4.8, 14);
    private static final MapCodec<EraserBlock> CODEC = simpleCodec(EraserBlock::new);

    public EraserBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(LOOK, Look.CLOSED));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LOOK);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPES[state.getValue(FACING).get2DDataValue()]; }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new EraserBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (l, p, s, entity) -> ((EraserBlockEntity) entity).serverTick();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof EraserBlockEntity eraser) {
            eraser.dismantle();
        }
        super.onRemove(state, level, pos, next, moved);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(Registry.EPROM_WRITTEN.get())) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof EraserBlockEntity eraser) {
            eraser.insert(player, stack);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof EraserBlockEntity eraser) {
            eraser.use(player);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
