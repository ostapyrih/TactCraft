package tactcraft.mod.block;

import com.mojang.serialization.MapCodec;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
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

/** A packet radio modem with a built-in transmitter. */
public final class RadioModemBlock extends FacingBlock implements EntityBlock {
    enum Lamps implements StringRepresentable {
        OFF, ON, RX, TX;

        @Override
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    static final EnumProperty<Lamps> LAMPS = EnumProperty.create("lamps", Lamps.class);
    private static final VoxelShape[] SHAPES = shapes(1, 0, 2.15, 15, 3.5, 13);
    private static final MapCodec<RadioModemBlock> CODEC = simpleCodec(RadioModemBlock::new);

    public RadioModemBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(LAMPS, Lamps.OFF));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LAMPS);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new RadioModemBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (l, p, s, entity) -> ((RadioModemBlockEntity) entity).serverTick();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof RadioModemBlockEntity modem) {
            for (var cable = modem.pullCable(); cable != null; cable = modem.pullCable()) {
                Cables.drop(level, pos, cable);
            }
        }
        super.onRemove(state, level, pos, next, moved);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        boolean serial = stack.is(Registry.SERIAL_CABLE.get()), coax = stack.is(Registry.COAX_CABLE.get());
        if (!serial && !coax && !stack.is(Registry.SCREWDRIVER.get())) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof RadioModemBlockEntity modem) {
            if (serial) {
                Cables.useSerialCable(player, stack, modem, -1);
            } else if (coax) {
                Cables.useCoax(player, stack, pos);
            } else {
                Cables.unscrew(player, modem);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof RadioModemBlockEntity modem) {
            Component text = modem.describe();
            player.displayClientMessage(text, true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
