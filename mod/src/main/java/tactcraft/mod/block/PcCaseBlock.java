package tactcraft.mod.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import tactcraft.mod.Registry;
import tactcraft.mod.computer.FloppyItem;

/**
 * The computer itself. An empty hand presses the power switch, a floppy goes into a drive, sneaking with an
 * empty hand takes it out, and a screwdriver opens the case.
 */
public final class PcCaseBlock extends FacingBlock implements EntityBlock {
    public static final double HEIGHT = 5.35;
    public static final BooleanProperty ON = BooleanProperty.create("on");
    public static final BooleanProperty DISK = BooleanProperty.create("disk");

    private static final MapCodec<PcCaseBlock> CODEC = simpleCodec(PcCaseBlock::new);
    private static final VoxelShape[] SHAPES = shapes(0.5, 0, 0, 15.5, HEIGHT, 15.4);

    public PcCaseBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(ON, false).setValue(DISK, false));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(ON, DISK);
    }

    /** Includes the part of a monitor that reaches down into this block, or one could not click it there. */
    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape shape = SHAPES[state.getValue(FACING).get2DDataValue()];
        BlockState above = level.getBlockState(pos.above());
        if (above.getBlock() instanceof MonitorBlock && above.getValue(MonitorBlock.ON_CASE)) {
            shape = Shapes.or(shape, above.getShape(level, pos.above(), context).move(0, 1, 0));
        }
        return shape;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(FACING).get2DDataValue()];
    }

    /**
     * The light thread asks this. By default it would call getShape, which reads the block above, and reading
     * blocks from that thread can freeze a server that is stopping.
     */
    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) { return true; }

    private static boolean hitsMonitor(BlockPos pos, BlockHitResult hit) {
        return hit.getLocation().y - pos.getY() > HEIGHT / 16 + 1e-4;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        boolean screwdriver = stack.is(Registry.SCREWDRIVER.get());
        if (hitsMonitor(pos, hit) || !screwdriver && !(stack.getItem() instanceof FloppyItem)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PcCaseBlockEntity computer) {
            if (screwdriver) {
                player.openMenu(computer, pos);
            } else {
                computer.insertFloppy(player, stack);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (hitsMonitor(pos, hit)) {
            return KeyboardBlock.openTerminal(level, pos.above(), player);
        }
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;  // building against the case must not switch it off
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PcCaseBlockEntity computer) {
            if (player.isSecondaryUseActive()) {
                computer.ejectFloppy(player);
            } else {
                computer.togglePower(player);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof PcCaseBlockEntity computer) {
            computer.dismantle();
        }
        super.onRemove(state, level, pos, next, moved);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PcCaseBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (l, p, s, entity) -> ((PcCaseBlockEntity) entity).serverTick();
    }
}
