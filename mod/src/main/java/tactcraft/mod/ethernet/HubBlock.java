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

/** An Ethernet hub or switch: sockets for twisted pair in front, the mains and one for coaxial cable at the back. */
public final class HubBlock extends FacingBlock implements EntityBlock {
    static final BooleanProperty ON = BooleanProperty.create("on");
    private static final VoxelShape[] SHAPES = shapes(0.5, 0, 1.3, 15.5, 3.6, 14.4);
    private static final double HEIGHT = 1.67, LAMP_HEIGHT = 2.815;

    /** A hub repeats what it hears to all others. A switch sends it only to where its receiver is, so each socket has its own ten megabits. */
    public enum Kind {
        HUB(6, 2.2, 2.25, 1.75, 9),
        /** Its watts are an estimate: no data of a switch from 1990 was to be found. */
        SWITCH(8, 1.919, 1.6875, 1.75, 35);

        /** Sockets for twisted pair, which is also the number of the coaxial one. */
        public final int sockets;
        public final double watts;
        private final double first, pitch, lamp;

        Kind(int sockets, double first, double pitch, double lamp, double watts) {
            this.sockets = sockets;
            this.first = first;
            this.pitch = pitch;
            this.lamp = lamp;
            this.watts = watts;
        }
    }

    public final Kind kind;
    private final MapCodec<HubBlock> codec;

    public HubBlock(Kind kind, Properties properties) {
        super(properties);
        this.kind = kind;
        codec = simpleCodec(p -> new HubBlock(kind, p));
        registerDefaultState(defaultBlockState().setValue(ON, false));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return codec; }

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
        Kind kind = kind(state);
        return turned(state.getValue(FACING), port == kind.sockets ? new Vec3(12, 2, 14.4) : new Vec3(kind.first + kind.pitch * port, HEIGHT, 1.25));
    }

    /** Where the lamp of a socket is. */
    public static Vec3 lamp(BlockState state, int port) {
        Kind kind = kind(state);
        return turned(state.getValue(FACING), new Vec3(kind.lamp + kind.pitch * port, LAMP_HEIGHT, 1.32));
    }

    static Kind kind(BlockState state) { return ((HubBlock) state.getBlock()).kind; }

    public static boolean isOn(BlockState state) { return state.getValue(ON); }

    /** Which way a cable leaves a socket. */
    public static Direction out(BlockState state, int port) {
        return port == kind(state).sockets ? state.getValue(FACING).getOpposite() : state.getValue(FACING);
    }

    /** The socket under the cross-hair, or -1. */
    static int at(BlockState state, BlockHitResult hit) {
        Direction facing = state.getValue(FACING);
        if (hit.getDirection() == facing.getOpposite()) {
            return kind(state).sockets;
        }
        if (hit.getDirection() != facing) {
            return -1;
        }
        Direction left = facing.getClockWise();  // model x grows this way
        Vec3 at = hit.getLocation().subtract(Vec3.atBottomCenterOf(hit.getBlockPos()));
        return Math.clamp(Math.round((8 + 16 * (at.x * left.getStepX() + at.z * left.getStepZ()) - kind(state).first) / kind(state).pitch), 0, kind(state).sockets - 1);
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
                for (int i = port < 0 ? 0 : port; i <= (port < 0 ? kind.sockets : port) && !NetworkCabling.unscrew(player, hub, i); i++) { }
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof HubBlockEntity hub) {
            hub.describe(player, kind == Kind.SWITCH && at(state, hit) >= 0 ? at(state, hit) : -1);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
