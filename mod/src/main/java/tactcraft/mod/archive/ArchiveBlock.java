package tactcraft.mod.archive;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.FacingBlock;

/** Programs of players, for a computer or a modem at its serial port. */
public final class ArchiveBlock extends FacingBlock implements EntityBlock {
    static final BooleanProperty ON = BooleanProperty.create("on");
    private static final VoxelShape[] SHAPES = shapes(1.8, 0, 1.6, 14.2, 9.6, 15.2);
    private static final MapCodec<ArchiveBlock> CODEC = simpleCodec(ArchiveBlock::new);

    public ArchiveBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(ON, false));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(ON);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ArchiveBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (l, p, s, entity) -> ((ArchiveBlockEntity) entity).serverTick();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof ArchiveBlockEntity archive) {
            if (archive.pullCable()) {
                Cables.drop(level, pos, Registry.SERIAL_CABLE);
            }
            if (!level.isClientSide) {
                archive.ethernetSockets().remove();
                archive.clearShelf();
            }
        }
        super.onRemove(state, level, pos, next, moved);
    }

    /** Whether the point is nearer to the network socket than to the serial one. */
    private static boolean isAtNetwork(BlockState state, BlockPos pos, BlockHitResult hit) {
        Vec3 at = hit.getLocation().subtract(Vec3.atLowerCornerOf(pos));
        Direction facing = state.getValue(FACING);
        return at.distanceToSqr(turned(facing, ArchiveBlockEntity.NETWORK)) < at.distanceToSqr(turned(facing, ArchiveBlockEntity.SERIAL));
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        boolean cable = stack.is(Registry.SERIAL_CABLE.get());
        if (!cable && !stack.is(Registry.SCREWDRIVER.get()) && !stack.is(Registry.NETWORK_UTP_CABLE.get())) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ArchiveBlockEntity archive) {
            // A screwdriver takes the cable that it points at, or else the only one
            boolean network = isAtNetwork(state, pos, hit) || archive.cable(0) == null;
            if (!cable && network && archive.ethernetSockets().use(player, stack, hit.getLocation())) {
                return ItemInteractionResult.SUCCESS;
            }
            if (cable) {
                Cables.useSerialCable(player, stack, archive, -1);
            } else if (archive.pullCable()) {
                Cables.click(level, pos, 0.8F);
                player.getInventory().placeItemBackInInventory(Registry.SERIAL_CABLE.toStack());
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ArchiveBlockEntity archive) {
            player.displayClientMessage(archive.describe(), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
