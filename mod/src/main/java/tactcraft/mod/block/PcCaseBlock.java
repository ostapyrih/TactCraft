package tactcraft.mod.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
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
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import tactcraft.mod.Registry;
import tactcraft.mod.computer.FloppyItem;
import tactcraft.mod.ethernet.NetworkCabling;

/**
 * The computer itself. An empty hand presses the switch or the lever of a drive it points at, or takes a floppy
 * that sticks out. A screwdriver opens the case. With electricity, sneaking takes the mains plug.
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

    static boolean hitsMonitor(BlockPos pos, BlockHitResult hit) {
        return hit.getLocation().y - pos.getY() > HEIGHT / 16 + 1e-4;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        boolean screwdriver = stack.is(Registry.SCREWDRIVER.get());
        boolean cable = stack.is(Registry.VIDEO_CABLE.get());
        if (hitsMonitor(pos, hit)) {
            // As if the monitor had been clicked.
            return level.getBlockState(pos.above()).useItemOn(stack, level, player, hand, hit.withPosition(pos.above()));
        }
        boolean serial = stack.is(Registry.SERIAL_CABLE.get()) || stack.is(Registry.PHONE_DATA_CABLE.get());
        boolean parallel = stack.is(Registry.PARALLEL_CABLE.get());
        boolean network = NetworkCabling.isPart(stack);
        if (!screwdriver && !cable && !serial && !parallel && !network && !(stack.getItem() instanceof FloppyItem)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PcCaseBlockEntity computer) {
            int port = CaseBack.at(level, hit);
            if (screwdriver) {
                if (!Cables.unscrew(player, computer, port)) {
                    player.openMenu(computer, pos);
                }
            } else if (serial) {
                Cables.useSerialCable(player, stack, computer, port);
            } else if (parallel) {
                Cables.useParallelCable(player, stack, computer, port);
            } else if (network) {
                if (Cables.isWrongPort(computer, port, CaseBack.Card.ETHERNET)) {
                    Cables.say(player, "wrong_port");
                } else {
                    NetworkCabling.use(player, stack, computer, port);
                }
            } else if (cable) {
                Cables.useVideoCable(player, stack, computer, port);
            } else {
                CaseFront part = CaseFront.at(level, hit);
                computer.insertFloppy(player, stack, part == null ? -1 : part.drive);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (hitsMonitor(pos, hit)) {
            return level.getBlockState(pos.above()).useWithoutItem(level, player, hit.withPosition(pos.above()));
        }
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;  // building against the case must not switch it off
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PcCaseBlockEntity computer) {
            int port = CaseBack.at(level, hit);
            if (Cables.plugIn(player, computer)) {
                return InteractionResult.CONSUME;
            }
            if (computer.network().isPort(port)) {
                computer.network().describe(player, port);
            } else {
                computer.press(player, CaseFront.at(level, hit));
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** The lower part of a monitor is inside this block, but a mains cord or an empty sneaking hand there means the monitor. */
    public static void mainsClick(PlayerInteractEvent.RightClickBlock event) {
        BlockPos pos = event.getPos(), above = pos.above();
        Player player = event.getEntity();
        if (!(event.getLevel().getBlockState(pos).getBlock() instanceof PcCaseBlock) || !hitsMonitor(pos, event.getHitVec())) {
            return;
        }
        ItemStack stack = player.getItemInHand(event.getHand());
        BlockHitResult hit = event.getHitVec().withPosition(above);
        if (isMainsCord(stack)) {
            InteractionResult result = stack.onItemUseFirst(new UseOnContext(player, event.getHand(), hit));
            if (result.consumesAction()) {
                event.setCancellationResult(result);
                event.setCanceled(true);
            }
        } else if (player.isShiftKeyDown() && stack.isEmpty()) {
            var click = new PlayerInteractEvent.RightClickBlock(player, event.getHand(), above, hit);
            NeoForge.EVENT_BUS.post(click);
            if (click.isCanceled()) {
                event.setCancellationResult(click.getCancellationResult());
                event.setCanceled(true);
            }
        }
    }

    /** The API of VoltCraft does not name its cords. */
    private static boolean isMainsCord(ItemStack stack) {
        var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id.getNamespace().equals("voltcraft") && id.getPath().startsWith("cord_");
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
