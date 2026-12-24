package tactcraft.mod.radio;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import tactcraft.mod.client.ClientAccess;

/** A spectrum analyser. A click opens its screen. */
public final class AnalyzerBlock extends RadioDeviceBlock {
    private static final MapCodec<AnalyzerBlock> CODEC = simpleCodec(AnalyzerBlock::new);

    public AnalyzerBlock(Properties properties) { super(properties, shapes(0.5, 0, 0.5, 15.5, 10.7, 14.5)); }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new AnalyzerBlockEntity(pos, state); }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) {
            ClientAccess.openAnalyzer(pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
