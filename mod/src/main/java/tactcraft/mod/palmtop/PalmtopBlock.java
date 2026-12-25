package tactcraft.mod.palmtop;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.FacingBlock;
import tactcraft.mod.client.ClientAccess;
import tactcraft.mod.computer.MemoryCardItem;

/** A palmtop on a table. The lid is open while it works. */
public final class PalmtopBlock extends FacingBlock implements EntityBlock {
    public static final BooleanProperty OPEN = BooleanProperty.create("open");
    private static final VoxelShape[] CLOSED_SHAPES = shapes(1, 0, 3.4, 15.1, 3.1, 12.9), OPEN_SHAPES = shapes(1, 0, 3.4, 15.1, 10.6, 13.2);
    private static final MapCodec<PalmtopBlock> CODEC = simpleCodec(PalmtopBlock::new);

    public PalmtopBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(OPEN, false));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(OPEN);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return (state.getValue(OPEN) ? OPEN_SHAPES : CLOSED_SHAPES)[state.getValue(FACING).get2DDataValue()];
    }

    /** Where the slot for memory cards is, on the right of somebody who uses it. */
    public static Direction cardSide(BlockState state) { return state.getValue(FACING).getCounterClockWise(); }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new PalmtopBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (l, p, s, entity) -> ((PalmtopBlockEntity) entity).serverTick();
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PalmtopBlockEntity palmtop) {
            palmtop.setItem(stack.copyWithCount(1));
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && !level.isClientSide && level.getBlockEntity(pos) instanceof PalmtopBlockEntity palmtop) {
            Block.popResource(level, pos, palmtop.takeItem());
        }
        super.onRemove(state, level, pos, next, moved);
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, Player player) {
        return Registry.PALMTOP_ITEM.toStack();  // a new one: two with the same disk could not both work
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        boolean cable = stack.is(Registry.SERIAL_CABLE.get()) || stack.is(Registry.PHONE_DATA_CABLE.get());
        boolean card = stack.getItem() instanceof MemoryCardItem;
        if (!cable && !card && !stack.is(Registry.SCREWDRIVER.get())) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PalmtopBlockEntity palmtop) {
            if (card) {
                ItemStack before = palmtop.swapCard(stack.split(1));
                player.getInventory().placeItemBackInInventory(before);
            } else if (cable) {
                Cables.useSerialCable(player, stack, palmtop, -1);
            } else {
                Cables.unscrewSerial(player, palmtop, 0);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Opens the lid and looks at the screen, or takes the memory card out at its side. When sneaking, puts the palmtop into the pocket. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (hit.getDirection() == cardSide(state) && !player.isSecondaryUseActive() && player.getMainHandItem().isEmpty()
                && level.getBlockEntity(pos) instanceof PalmtopBlockEntity palmtop && palmtop.hasCard()) {
            if (!level.isClientSide) {
                player.getInventory().placeItemBackInInventory(palmtop.swapCard(ItemStack.EMPTY));
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (level.isClientSide) {
            if (!player.isSecondaryUseActive()) {
                ClientAccess.openTerminal(pos);
            }
        } else if (level.getBlockEntity(pos) instanceof PalmtopBlockEntity palmtop) {
            if (player.isSecondaryUseActive()) {
                ItemStack item = palmtop.takeItem();
                level.removeBlock(pos, false);
                player.getInventory().placeItemBackInInventory(item);
            } else if (!palmtop.isOn()) {
                palmtop.togglePower(player);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
