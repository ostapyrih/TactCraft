package tactcraft.mod.telephone;

import tactcraft.mod.block.DeviceButton;
import net.minecraft.sounds.SoundSource;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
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

/** A telephone modem: it dials other computers and answers their calls. */
public final class PhoneModemBlock extends FacingBlock implements EntityBlock {
    static final BooleanProperty ON = BooleanProperty.create("on");
    private static final VoxelShape[] SHAPES = shapes(1.5, 0, 2.3, 14.5, 3.2, 13.3);
    private static final MapCodec<PhoneModemBlock> CODEC = simpleCodec(PhoneModemBlock::new);

    public PhoneModemBlock(Properties properties) {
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
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new PhoneModemBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (l, p, s, entity) -> ((PhoneModemBlockEntity) entity).serverTick();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof PhoneModemBlockEntity modem) {
            for (var cable = modem.pullCable(); cable != null; cable = modem.pullCable()) {
                Cables.drop(level, pos, cable);
            }
        }
        super.onRemove(state, level, pos, next, moved);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        boolean serial = stack.is(Registry.SERIAL_CABLE.get()), telephone = Wire.of(stack) != null;
        if (!serial && !telephone && !stack.is(Registry.SCREWDRIVER.get())) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PhoneModemBlockEntity modem) {
            if (serial) {
                Cables.useSerialCable(player, stack, modem, -1);
            } else if (telephone) {
                Lines.useCable(player, stack, modem, -1);
            } else {
                unscrew(player, modem);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PhoneModemBlockEntity modem) {
            if (DeviceButton.at(level, hit) != null) {
                modem.togglePower();
                level.playSound(null, pos, Registry.SOUND_POWER_SWITCH.get(), SoundSource.BLOCKS, 0.4F, 1.3F);
                return InteractionResult.CONSUME;
            }
            Component text = modem.describe();
            player.displayClientMessage(text, true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** A screwdriver takes off its cables, one by one. */
    private static void unscrew(Player player, PhoneModemBlockEntity modem) {
        var cable = modem.pullCable();
        if (cable != null) {
            Cables.click(player.level(), modem.getBlockPos(), 0.8F);
            player.getInventory().placeItemBackInInventory(cable.toStack());
        }
    }
}
