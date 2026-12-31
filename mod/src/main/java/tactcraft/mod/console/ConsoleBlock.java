package tactcraft.mod.console;

import com.mojang.serialization.MapCodec;
import java.util.List;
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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.DeviceButton;
import tactcraft.mod.block.FacingBlock;
import tactcraft.mod.tv.AvCables;
import tactcraft.mod.tv.TvInput;

/** A game console. {@link ConsoleBlockEntity} does the work. */
public final class ConsoleBlock extends FacingBlock implements EntityBlock {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    /** Whether a cartridge is in it. */
    public static final BooleanProperty LOADED = BooleanProperty.create("loaded");
    /** At the front, in pixels of a model that faces north. */
    public static final List<AABB> BUTTONS = List.of(new AABB(11.2, 2, 2.6, 13, 3, 3), new AABB(9, 2, 2.6, 10.8, 3, 3));
    /** At the back. */
    public static final Vec3 ANTENNA_SOCKET = new Vec3(4.5, 2, 13), VIDEO_SOCKET = new Vec3(8, 2, 13), SOUND_SOCKET = new Vec3(9.2, 2, 13);
    /** Where the cords of the gamepads go in, in front. */
    public static final List<Vec3> GAMEPAD_SOCKETS = List.of(new Vec3(7, 1.5, 3), new Vec3(4.2, 1.5, 3));
    private static final double TOP = 4;
    private static final VoxelShape[] EMPTY = shapes(2, 0, 3, 14, TOP, 13), FULL = shapes(2, 0, 3, 14, 7.5, 13);
    private static final MapCodec<ConsoleBlock> CODEC = simpleCodec(ConsoleBlock::new);

    public ConsoleBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(LIT, false).setValue(LOADED, false));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LIT, LOADED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return (state.getValue(LOADED) ? FULL : EMPTY)[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ConsoleBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (l, p, s, entity) -> ((ConsoleBlockEntity) entity).serverTick();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof ConsoleBlockEntity console) {
            console.dropContents();
        }
        super.onRemove(state, level, pos, next, moved);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        TvInput cable = AvCables.kind(stack);
        boolean cartridge = stack.getItem() instanceof CartridgeItem, gamepad = stack.is(Registry.CONSOLE_GAMEPAD.get()), tool = stack.is(Registry.SCREWDRIVER.get());
        boolean parallel = stack.is(Registry.PARALLEL_CABLE.get());
        if (cable == null && !cartridge && !gamepad && !tool && !parallel || DeviceButton.at(level, hit) != null) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ConsoleBlockEntity console) {
            if (cable != null) {
                AvCables.use(player, stack, console, -1);
            } else if (parallel) {
                Cables.useParallelCable(player, stack, console, -1);
            } else if (cartridge) {
                console.insert(player, stack);
            } else if (gamepad) {
                console.plugIn(player, stack);
            } else {
                console.unplug(player, hit.getDirection() == state.getValue(FACING));
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ConsoleBlockEntity console) {
            DeviceButton button = DeviceButton.at(level, hit);
            if (button != null && button.index() == 0) {
                console.togglePower();
            } else if (button != null) {
                console.reset();
            } else if (state.getValue(LOADED) && (hit.getDirection() == Direction.UP || hit.getLocation().y - pos.getY() > TOP / 16)) {
                console.eject(player);
            } else {
                console.play((net.minecraft.server.level.ServerPlayer) player);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
