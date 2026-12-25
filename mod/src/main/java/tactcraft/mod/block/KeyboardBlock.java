package tactcraft.mod.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import tactcraft.mod.client.ClientAccess;

/** A keyboard with a cord of its own. */
public final class KeyboardBlock extends FacingBlock implements EntityBlock {
    private static final MapCodec<KeyboardBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(propertiesCodec(),
            Codec.STRING.xmap(Kind::valueOf, Kind::name).fieldOf("kind").forGetter(KeyboardBlock::kind)).apply(i, KeyboardBlock::new));
    private static final VoxelShape[] SHAPES = shapes(0.2, 0, 3.7, 15.8, 2.2, 12.7);

    /** XT and AT share a plug but not a language. The third speaks like an AT through a smaller plug. */
    public enum Kind { XT, AT, PS2 }

    private final Kind kind;

    public KeyboardBlock(Properties properties, Kind kind) {
        super(properties);
        this.kind = kind;
    }

    public Kind kind() { return kind; }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new KeyboardBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (l, p, s, entity) -> ((KeyboardBlockEntity) entity).serverTick();
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && placer instanceof Player player && level.getBlockEntity(pos) instanceof KeyboardBlockEntity keyboard) {
            Cables.plugIntoNearest(keyboard, player);
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.isSecondaryUseActive() && player.getMainHandItem().isEmpty()) {
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof KeyboardBlockEntity keyboard) {
                Cables.takePlug(player, keyboard);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return openTerminal(level, pos, player);
    }

    /** Opens the screen of the computer this peripheral is connected to. */
    static InteractionResult openTerminal(Level level, BlockPos peripheral, Player player) {
        BlockPos pcCase = Connections.findCase(level, peripheral);
        if (level.isClientSide) {
            if (pcCase == null) {
                player.displayClientMessage(
                        Component.translatable(level.getBlockState(peripheral).getBlock() instanceof KeyboardBlock
                                ? "message.tactcraft.keyboard_loose" : "message.tactcraft.monitor_loose"), true);
            } else {
                ClientAccess.openTerminal(pcCase);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
