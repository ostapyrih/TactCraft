package tactcraft.mod.radio;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import tactcraft.mod.Registry;
import tactcraft.mod.block.DeviceButton;
import tactcraft.mod.client.ClientAccess;

/** A spectrum analyser. A click opens its screen, or presses its power button. */
public final class AnalyzerBlock extends RadioDeviceBlock {
    private static final MapCodec<AnalyzerBlock> CODEC = simpleCodec(AnalyzerBlock::new);

    /** Whether it is switched on. */
    public static final BooleanProperty ON = BlockStateProperties.LIT;

    public AnalyzerBlock(Properties properties) {
        super(properties, shapes(0.5, 0, 0.5, 15.5, 10.7, 14.5));
        registerDefaultState(defaultBlockState().setValue(ON, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(ON);
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new AnalyzerBlockEntity(pos, state); }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (DeviceButton.at(level, hit) != null) {
            if (!level.isClientSide) {
                level.setBlock(pos, state.cycle(ON), Block.UPDATE_ALL);
                level.playSound(null, pos, Registry.SOUND_POWER_SWITCH.get(), SoundSource.BLOCKS, 0.4F, 1.3F);
            }
        } else if (!state.getValue(ON)) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.tactcraft.analyzer_off"), true);
            }
        } else if (level.isClientSide) {
            ClientAccess.openAnalyzer(pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
