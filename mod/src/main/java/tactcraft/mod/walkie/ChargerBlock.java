package tactcraft.mod.walkie;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.FacingBlock;
import tactcraft.mod.palmtop.PalmtopItem;
import tactcraft.mod.palmtop.PortableDriveItem;

public final class ChargerBlock extends FacingBlock implements EntityBlock {
    private static final VoxelShape[] SHAPES = shapes(3.3, 0, 3.4, 12.7, 5, 12.9);
    private static final MapCodec<ChargerBlock> CODEC = simpleCodec(ChargerBlock::new);

    public ChargerBlock(Properties properties) { super(properties); }

    /** A palmtop does not fit. It has a socket of its own. */
    private static boolean isFor(ItemStack stack) { return stack.getItem() instanceof Rechargeable && !(stack.getItem() instanceof PalmtopItem)
            && !(stack.getItem() instanceof PortableDriveItem); }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ChargerBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (l, p, s, entity) -> ((ChargerBlockEntity) entity).serverTick();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof ChargerBlockEntity charger && !level.isClientSide) {
            Block.popResource(level, pos, charger.swap(ItemStack.EMPTY));
            if (charger.unplug()) {
                Block.popResource(level, pos, Registry.PHONE_DATA_CABLE.toStack());
            }
        }
        super.onRemove(state, level, pos, next, moved);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        boolean cable = stack.is(Registry.PHONE_DATA_CABLE.get()), screwdriver = stack.is(Registry.SCREWDRIVER.get());
        if (!cable && !screwdriver && !isFor(stack)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide || !(level.getBlockEntity(pos) instanceof ChargerBlockEntity charger)) {
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (cable) {
            Cables.useSerialCable(player, stack, charger, -1);
        } else if (screwdriver) {
            if (charger.unplug()) {
                Cables.click(level, pos, 0.8F);
                player.getInventory().placeItemBackInInventory(Registry.PHONE_DATA_CABLE.toStack());
            }
        } else {
            player.setItemInHand(hand, charger.swap(stack.copy()));
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ChargerBlockEntity charger) {
            if (player.isSecondaryUseActive() || charger.content().isEmpty()) {
                charger.tell(player);
            } else {
                player.getInventory().placeItemBackInInventory(charger.swap(ItemStack.EMPTY));
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
