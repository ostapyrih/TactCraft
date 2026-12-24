package tactcraft.mod.telephone;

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
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.FacingBlock;

/** A small telephone exchange: 24 sockets at the front, the serial port, mains and battery at the back. */
public final class ExchangeBlock extends FacingBlock implements EntityBlock {
    static final BooleanProperty ON = BooleanProperty.create("on");
    private static final VoxelShape[] SHAPES = shapes(1.45, 0, 0.28, 14.55, 16, 15);
    private static final MapCodec<ExchangeBlock> CODEC = simpleCodec(ExchangeBlock::new);

    public ExchangeBlock(Properties properties) {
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
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ExchangeBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (l, p, s, entity) -> ((ExchangeBlockEntity) entity).serverTick();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof ExchangeBlockEntity exchange) {
            exchange.dismantle();
        }
        super.onRemove(state, level, pos, next, moved);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        boolean line = Wire.of(stack) != null, serial = stack.is(Registry.SERIAL_CABLE.get()),
                battery = stack.is(Registry.EXCHANGE_BATTERY.get());
        if (!line && !serial && !battery && !stack.is(Registry.SCREWDRIVER.get())) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ExchangeBlockEntity exchange) {
            int socket = ExchangeSockets.at(level, hit);
            if (line) {
                Lines.useCable(player, stack, exchange, socket);
            } else if (serial) {
                Cables.useSerialCable(player, stack, exchange, -1);
            } else if (battery) {
                exchange.insertBattery(player, stack);
            } else {
                exchange.unscrew(player, socket, hit.getDirection() == state.getValue(FACING).getOpposite(), ExchangeSockets.isTrunk(level, hit));
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ExchangeBlockEntity exchange) {
            player.displayClientMessage(exchange.describe(), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
