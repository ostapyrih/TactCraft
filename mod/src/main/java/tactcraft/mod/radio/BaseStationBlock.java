package tactcraft.mod.radio;

import com.mojang.serialization.MapCodec;
import java.util.Locale;
import net.minecraft.core.BlockPos;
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
import tactcraft.mod.block.DeviceButton;
import tactcraft.mod.client.ClientAccess;

/** A radio for the table. Holding the use key on it talks, its display and knob open the panel. */
public final class BaseStationBlock extends RadioDeviceBlock {
    enum Lamps implements StringRepresentable {
        OFF, RX, TX;

        @Override
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    static final EnumProperty<Lamps> LAMPS = EnumProperty.create("lamps", Lamps.class);
    private static final MapCodec<BaseStationBlock> CODEC = simpleCodec(BaseStationBlock::new);

    public BaseStationBlock(Properties properties) {
        super(properties, shapes(0.5, 0, 0.95, 15.5, 5.3, 14));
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
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new BaseStationBlockEntity(pos, state); }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (DeviceButton.at(level, hit) != null) {
            if (level.isClientSide) {
                ClientAccess.openRadio(pos);
            }
        } else if (!level.isClientSide && level.getBlockEntity(pos) instanceof BaseStationBlockEntity station) {
            station.talk(player);
        }
        return InteractionResult.CONSUME;  // no swinging arm while talking
    }
}
