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

/** A mouse with two buttons and a cord of its own, for a COM port or for the mouse socket of a PS/2 board. */
public final class MouseBlock extends FacingBlock implements EntityBlock {
    private static final MapCodec<MouseBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(propertiesCodec(),
            Codec.BOOL.fieldOf("serial").forGetter(b -> b.serial)).apply(i, MouseBlock::new));
    private static final VoxelShape[] SHAPES = shapes(6, 0, 5, 10, 2, 11);

    private final boolean serial;

    public MouseBlock(Properties properties, boolean serial) {
        super(properties);
        this.serial = serial;
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return serial ? new SerialMouseBlockEntity(pos, state) : new MouseBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (l, p, s, entity) -> {
            if (entity instanceof SerialMouseBlockEntity mouse) {
                mouse.serverTick();
            } else if (entity instanceof MouseBlockEntity mouse) {
                mouse.serverTick();
            }
        };
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && placer instanceof Player player) {
            Cables.plugIntoNearest(level.getBlockEntity(pos), player);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof SerialMouseBlockEntity mouse) {
            mouse.unplug();
        }
        super.onRemove(state, level, pos, next, moved);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        BlockEntity mouse = level.getBlockEntity(pos);
        if (player.isSecondaryUseActive() && player.getMainHandItem().isEmpty()) {
            if (!level.isClientSide) {
                Cables.takePlug(player, mouse);
            }
        } else if (level.isClientSide) {
            BlockPos pcCase = mouse instanceof SerialMouseBlockEntity m ? m.computerPos() : Connections.findCase(level, pos);
            if (pcCase == null) {
                player.displayClientMessage(Component.translatable("message.tactcraft.mouse_loose"), true);
            } else {
                ClientAccess.openTerminal(pcCase);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
