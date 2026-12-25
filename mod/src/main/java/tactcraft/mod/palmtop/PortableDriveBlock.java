package tactcraft.mod.palmtop;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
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
import tactcraft.emulator.FloppyType;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.FacingBlock;
import tactcraft.mod.computer.FloppyItem;

/** A portable floppy drive on a table. An empty hand takes the floppy out; when sneaking, it takes the drive along. */
public final class PortableDriveBlock extends FacingBlock implements EntityBlock {
    public static final BooleanProperty ON = BooleanProperty.create("on"), DISK = BooleanProperty.create("disk");
    private static final VoxelShape[] SHAPES = shapes(3.5, 0, 3, 12.5, 2.2, 13.6);
    private static final MapCodec<PortableDriveBlock> CODEC = simpleCodec(PortableDriveBlock::new);

    public PortableDriveBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(ON, false).setValue(DISK, false));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(ON, DISK);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new PortableDriveBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (l, p, s, entity) -> ((PortableDriveBlockEntity) entity).serverTick();
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PortableDriveBlockEntity drive) {
            drive.setItem(stack.copyWithCount(1));
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && !level.isClientSide && level.getBlockEntity(pos) instanceof PortableDriveBlockEntity drive) {
            if (drive.unplug()) {
                Cables.drop(level, pos, Registry.SERIAL_CABLE);
            }
            Block.popResource(level, pos, drive.takeItem());
        }
        super.onRemove(state, level, pos, next, moved);
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, Player player) {
        return Registry.PORTABLE_DRIVE_ITEM.toStack();
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        boolean cable = stack.is(Registry.SERIAL_CABLE.get());
        if (!cable && !stack.is(Registry.SCREWDRIVER.get()) && !(stack.getItem() instanceof FloppyItem)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PortableDriveBlockEntity drive) {
            if (cable) {
                Cables.useSerialCable(player, stack, drive, -1);
            } else if (stack.getItem() instanceof FloppyItem floppy) {
                if (floppy.type() != FloppyType.F720K) {
                    player.displayClientMessage(Component.translatable("message.tactcraft.only_720k"), true);
                } else {
                    player.getInventory().placeItemBackInInventory(drive.swap(stack.split(1)));
                }
            } else if (drive.unplug()) {
                Cables.click(level, pos, 0.8F);
                player.getInventory().placeItemBackInInventory(Registry.SERIAL_CABLE.toStack());
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PortableDriveBlockEntity drive) {
            if (player.isSecondaryUseActive()) {
                if (drive.unplug()) {
                    player.getInventory().placeItemBackInInventory(Registry.SERIAL_CABLE.toStack());
                }
                ItemStack item = drive.takeItem();
                level.removeBlock(pos, false);
                player.getInventory().placeItemBackInInventory(item);
            } else if (drive.hasFloppy() && player.getMainHandItem().isEmpty()) {
                player.getInventory().placeItemBackInInventory(drive.swap(ItemStack.EMPTY));
            } else {
                player.displayClientMessage(drive.describe(), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
