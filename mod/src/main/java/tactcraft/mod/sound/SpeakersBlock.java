package tactcraft.mod.sound;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import tactcraft.mod.Registry;
import tactcraft.mod.block.DeviceButton;
import tactcraft.mod.block.FacingBlock;

/** Two speakers that stand left and right of a monitor, or in front of the player. */
public final class SpeakersBlock extends FacingBlock implements EntityBlock {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    /** At the front of the right one, in pixels of a model that faces north. */
    public static final AABB KNOB = new AABB(2.4, 0.9, 4.4, 4.1, 2.6, 5);
    /** At its back. */
    public static final Vec3 SOCKET = new Vec3(3.2, 2, 12);
    private static final VoxelShape[] LEFT = shapes(10.5, 0, 5, 15, 9, 12), RIGHT = shapes(1, 0, 5, 5.5, 9, 12);
    private static final MapCodec<SpeakersBlock> CODEC = simpleCodec(SpeakersBlock::new);

    public SpeakersBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(LIT, false));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LIT);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int turn = state.getValue(FACING).get2DDataValue();
        return Shapes.or(LEFT[turn], RIGHT[turn]);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new SpeakersBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (l, p, s, entity) -> ((SpeakersBlockEntity) entity).serverTick();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof SpeakersBlockEntity speakers) {
            AudioCables.drop(level, speakers);
        }
        super.onRemove(state, level, pos, next, moved);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        boolean cable = AudioCables.isCable(stack);
        if (!cable && !stack.is(Registry.SCREWDRIVER.get())) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof SpeakersBlockEntity speakers) {
            if (cable) {
                AudioCables.use(player, stack, speakers);
            } else {
                AudioCables.pull(player, speakers);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof SpeakersBlockEntity speakers) {
            if (DeviceButton.at(level, hit) != null) {
                speakers.turnKnob();
            }
            player.displayClientMessage(speakers.describe(), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
