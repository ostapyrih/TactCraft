package tactcraft.mod.block;

import tactcraft.mod.Registry;
import net.minecraft.sounds.SoundSource;
import com.mojang.serialization.MapCodec;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import tactcraft.mod.radio.RadioDeviceBlock;

/** A packet radio modem with a built-in transmitter. */
public final class RadioModemBlock extends RadioDeviceBlock {
    enum Lamps implements StringRepresentable {
        OFF, ON, RX, TX;

        @Override
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    static final EnumProperty<Lamps> LAMPS = EnumProperty.create("lamps", Lamps.class);
    private static final MapCodec<RadioModemBlock> CODEC = simpleCodec(RadioModemBlock::new);

    public RadioModemBlock(Properties properties) {
        super(properties, shapes(1, 0, 2.15, 15, 3.5, 13));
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
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new RadioModemBlockEntity(pos, state); }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof RadioModemBlockEntity modem) {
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
}
