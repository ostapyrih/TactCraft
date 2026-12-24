package tactcraft.mod.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import tactcraft.mod.client.ClientAccess;

public final class KeyboardBlock extends FacingBlock {
    private static final MapCodec<KeyboardBlock> CODEC = simpleCodec(KeyboardBlock::new);
    private static final VoxelShape[] SHAPES = shapes(0.2, 0, 3.7, 15.8, 2.2, 12.7);

    public KeyboardBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return openTerminal(level, pos, player);
    }

    /** Opens the screen of the computer this peripheral is connected to. */
    static InteractionResult openTerminal(Level level, BlockPos peripheral, Player player) {
        BlockPos pcCase = Connections.findCase(level, peripheral);
        if (level.isClientSide) {
            if (pcCase == null) {
                player.displayClientMessage(
                        net.minecraft.network.chat.Component.translatable("message.tactcraft.not_connected"), true);
            } else {
                ClientAccess.openTerminal(pcCase);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
