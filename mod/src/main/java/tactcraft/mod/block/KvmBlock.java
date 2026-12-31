package tactcraft.mod.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import tactcraft.mod.Registry;

/** A box with four buttons, one for each computer. */
public final class KvmBlock extends FacingBlock implements EntityBlock {
    public static final IntegerProperty SELECTED = IntegerProperty.create("selected", 1, KvmBlockEntity.COMPUTERS);
    private static final VoxelShape[] SHAPES = shapes(0.5, 0, 2, 15.5, 4.4, 14);
    private static final MapCodec<KvmBlock> CODEC = simpleCodec(KvmBlock::new);

    public KvmBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(SELECTED, 1));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(SELECTED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new KvmBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (l, p, s, entity) -> ((KvmBlockEntity) entity).serverTick();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && !level.isClientSide && level.getBlockEntity(pos) instanceof KvmBlockEntity box) {
            box.dropCables();
        }
        super.onRemove(state, level, pos, next, moved);
    }

    /** The computer whose button is nearest, from 0, or -1 for a click elsewhere than at the front. */
    public static int buttonAt(BlockState state, BlockHitResult hit) {
        if (hit.getDirection() != state.getValue(FACING)) {
            return -1;
        }
        Direction left = hit.getDirection().getClockWise();
        Vec3 at = hit.getLocation().subtract(Vec3.atBottomCenterOf(hit.getBlockPos()));
        double x = 8 + 16 * (at.x * left.getStepX() + at.z * left.getStepZ());
        return Math.clamp((int) Math.floor((14.5 - x) / 3.25), 0, KvmBlockEntity.COMPUTERS - 1);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        boolean video = stack.is(Registry.VIDEO_CABLE.get()) || stack.is(Registry.VGA_CABLE.get()), kvm = stack.is(Registry.KVM_CABLE.get());
        if (!video && !kvm && !stack.is(Registry.SCREWDRIVER.get())) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof KvmBlockEntity box) {
            if (video) {
                Cables.useVideoCable(player, stack, box, -1);
            } else if (kvm) {
                Cables.useKvmCable(player, stack, box);
            } else {
                Cables.unscrew(player, box);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof KvmBlockEntity box && !Cables.plugIn(player, box, -1)) {
            int button = buttonAt(state, hit), index = button < 0 ? (box.selected() + 1) % KvmBlockEntity.COMPUTERS : button;
            box.select(index);
            Cables.click(level, pos, 1.4F);
            player.displayClientMessage(Component.translatable(box.computer(index) == null ? "message.tactcraft.kvm_empty"
                    : "message.tactcraft.kvm_selected", index + 1), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
