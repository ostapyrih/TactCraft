package tactcraft.mod.ethernet;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import tactcraft.mod.Registry;
import tactcraft.mod.block.FacingBlock;

/** An Ethernet hub: sockets for twisted pair in front, the mains and one for coaxial cable at the back. */
public final class HubBlock extends FacingBlock implements EntityBlock {
    static final BooleanProperty ON = BooleanProperty.create("on");
    private static final VoxelShape[] SHAPES = shapes(0.5, 0, 1.3, 15.5, 3.6, 14.4);
    private static final MapCodec<HubBlock> CODEC = simpleCodec(HubBlock::new);
    private static final double FIRST = 2.2, PITCH = 2.25, HEIGHT = 1.67;

    public HubBlock(Properties properties) {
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

    /** Where a cable goes in, in blocks from the corner of the hub. */
    public static Vec3 socket(BlockState state, int port) {
        return turned(state.getValue(FACING), port == HubBlockEntity.BNC ? new Vec3(12, 2, 14.4) : new Vec3(FIRST + PITCH * port, HEIGHT, 1.25));
    }

    /** Which way a cable leaves a socket. */
    public static Direction out(BlockState state, int port) {
        return port == HubBlockEntity.BNC ? state.getValue(FACING).getOpposite() : state.getValue(FACING);
    }

    /** The socket under the cross-hair, or -1. */
    static int at(BlockState state, BlockHitResult hit) {
        Direction facing = state.getValue(FACING);
        if (hit.getDirection() == facing.getOpposite()) {
            return HubBlockEntity.BNC;
        }
        if (hit.getDirection() != facing) {
            return -1;
        }
        Direction left = facing.getClockWise();  // model x grows this way
        Vec3 at = hit.getLocation().subtract(Vec3.atBottomCenterOf(hit.getBlockPos()));
        return Math.clamp(Math.round((8 + 16 * (at.x * left.getStepX() + at.z * left.getStepZ()) - FIRST) / PITCH), 0, HubBlockEntity.SOCKETS - 1);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new HubBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (l, p, s, entity) -> ((HubBlockEntity) entity).serverTick();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!level.isClientSide && !state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof HubBlockEntity hub) {
            hub.disconnectAll();
        }
        super.onRemove(state, level, pos, next, moved);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (!NetworkCabling.isPart(stack) && !stack.is(Registry.SCREWDRIVER.get())) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof HubBlockEntity hub) {
            int port = at(state, hit);
            if (NetworkCabling.isPart(stack)) {
                NetworkCabling.use(player, stack, hub, port);
            } else {
                for (int i = port < 0 ? 0 : port; i <= (port < 0 ? HubBlockEntity.BNC : port) && !NetworkCabling.unscrew(player, hub, i); i++) { }
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof HubBlockEntity hub) {
            hub.describe(player, -1);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
