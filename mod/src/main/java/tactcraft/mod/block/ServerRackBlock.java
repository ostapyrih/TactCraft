package tactcraft.mod.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import tactcraft.mod.Registry;
import tactcraft.mod.computer.FloppyItem;
import tactcraft.mod.computer.MemoryCardItem;
import tactcraft.mod.ethernet.NetworkCabling;

/**
 * A 19 inch cabinet, two blocks high. Servers, a hub and a switch box go in from the hand; a screwdriver opens a server,
 * and with it a sneaking player takes things out again.
 */
public final class ServerRackBlock extends FacingBlock implements EntityBlock {
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    private static final VoxelShape[] LOWER = shapes(0.5, 0, 0.5, 15.5, 16, 15.3), UPPER = shapes(0.5, 0, 0.5, 15.5, 15.9, 15.3);
    private static final MapCodec<ServerRackBlock> CODEC = simpleCodec(ServerRackBlock::new);

    public ServerRackBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(HALF, DoubleBlockHalf.LOWER));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(HALF);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return (isLower(state) ? LOWER : UPPER)[state.getValue(FACING).get2DDataValue()];
    }

    // ---- Two halves ----

    private static boolean isLower(BlockState state) { return state.getValue(HALF) == DoubleBlockHalf.LOWER; }

    /** Position of the lower half, which has everything. */
    public static BlockPos base(BlockState state, BlockPos pos) { return isLower(state) ? pos : pos.below(); }

    /** The rack that a block belongs to, or null. */
    public static ServerRackBlockEntity rack(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof ServerRackBlock && level.getBlockEntity(base(state, pos)) instanceof ServerRackBlockEntity rack ? rack : null;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos above = context.getClickedPos().above();
        return above.getY() < context.getLevel().getMaxBuildHeight() && context.getLevel().getBlockState(above).canBeReplaced(context)
                ? super.getStateForPlacement(context) : null;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        level.setBlock(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return isLower(state) || level.getBlockState(pos.below()).is(this);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction side, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
        boolean toOther = side == (isLower(state) ? Direction.UP : Direction.DOWN);
        return toOther && !(other.is(this) && other.getValue(HALF) != state.getValue(HALF)) ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, side, other, level, pos, otherPos);
    }

    /** In creative mode breaking the upper half must not drop the lower one. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative() && !isLower(state) && level.getBlockState(pos.below()).is(this)) {
            level.setBlock(pos.below(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    /** The model of the lower half shows all of it. */
    @Override
    protected RenderShape getRenderShape(BlockState state) { return isLower(state) ? RenderShape.MODEL : RenderShape.INVISIBLE; }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return isLower(state) ? new ServerRackBlockEntity(pos, state) : null; }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide || !isLower(state) ? null : (l, p, s, entity) -> ((ServerRackBlockEntity) entity).serverTick();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && !level.isClientSide && level.getBlockEntity(pos) instanceof ServerRackBlockEntity rack) {
            rack.dismantle();
        }
        super.onRemove(state, level, pos, next, moved);
    }

    // ---- Hands ----

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        boolean screwdriver = stack.is(Registry.SCREWDRIVER.get()), coaxial = stack.is(Registry.COAX_CABLE.get());
        boolean serial = stack.is(Registry.SERIAL_CABLE.get()) || stack.is(Registry.PHONE_DATA_CABLE.get());
        boolean adapter = stack.is(Registry.ADAPTER.get()) || stack.is(Registry.SERIAL_RJ45_CABLE.get());
        boolean video = stack.is(Registry.VIDEO_CABLE.get()) || stack.is(Registry.VGA_CABLE.get());
        boolean parallel = stack.is(Registry.PARALLEL_CABLE.get()), network = NetworkCabling.isPart(stack);
        boolean medium = stack.getItem() instanceof FloppyItem || stack.getItem() instanceof MemoryCardItem || stack.is(Registry.TAPE_CASSETTE.get());
        RackLayout.Kind part = ServerRackBlockEntity.kindOf(stack);
        if (!screwdriver && !serial && !adapter && !video && !parallel && !network && !medium && part == null && !coaxial) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        ServerRackBlockEntity rack = level.isClientSide ? null : rack(level, pos);
        if (rack == null) {
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        RackLayout.Spot spot = RackLayout.at(rack.getBlockState(), rack.getBlockPos(), hit);
        RackServer server = spot != null && spot.kind() == RackLayout.Kind.SERVER ? rack.server(spot.shelf()) : null;
        int place = server == null ? -1 : RackLayout.placeAt(spot, server), port = place < 0 ? -1 : server.firstPort() + place;
        if (part != null) {
            ItemStack one = stack.copyWithCount(1);
            if (rack.insert(one, spot != null && spot.kind() == RackLayout.Kind.SERVER ? spot.shelf() : -1)) {
                PcCaseBlockEntity.forget(player, stack);
                stack.consume(1, player);
                Cables.click(level, rack.getBlockPos(), 0.7F);
            } else {
                Cables.say(player, "rack_full");
            }
        } else if (screwdriver) {
            useScrewdriver(player, rack, spot, server, place);
        } else if (video) {
            Cables.useVideoCable(player, stack, rack, -1);
        } else if (network) {
            int socket = spot == null || spot.kind() != RackLayout.Kind.HUB ? -1 : rack.hubSocketAt(spot);
            if (rack.hubKind() == null) {
                Cables.say(player, "rack_no_hub");
            } else {
                NetworkCabling.use(player, stack, rack, socket);
            }
        } else if (server == null) {
            Cables.say(player, "rack_point");
        } else if (stack.getItem() instanceof FloppyItem) {
            CaseFront front = RackLayout.frontAt(spot, server);
            server.insertFloppy(player, stack, front == null ? -1 : front.drive);
        } else if (stack.getItem() instanceof MemoryCardItem) {
            server.insertMemoryCard(player, stack);
        } else if (stack.is(Registry.TAPE_CASSETTE.get())) {
            server.insertTape(player, stack);
        } else if (port < 0) {
            Cables.say(player, "rack_point");
        } else if (serial) {
            Cables.useSerialCable(player, stack, rack, port);
        } else if (adapter) {
            Cables.useAdapter(player, stack, server, place);
        } else if (parallel) {
            Cables.useParallelCable(player, stack, rack, port);
        } else {
            Cables.say(player, "wrong_port");
        }
        return ItemInteractionResult.sidedSuccess(false);
    }

    private static void useScrewdriver(Player player, ServerRackBlockEntity rack, RackLayout.Spot spot, RackServer server, int place) {
        if (spot == null) {
            Cables.say(player, "rack_point");
        } else if (player.isSecondaryUseActive()) {
            if (server != null && server.isOn()) {
                Cables.say(player, "rack_running");
                return;
            }
            ItemStack out = rack.remove(spot.kind(), spot.shelf());
            if (!out.isEmpty()) {
                Cables.click(player.level(), rack.getBlockPos(), 0.7F);
                player.getInventory().placeItemBackInInventory(out);
            }
        } else if (server != null) {
            boolean cabled = place >= 0 && !server.card(place).isVideo() && !server.card(place).isNetwork();
            if (!(cabled && Cables.unscrew(player, server, place))) {
                player.openMenu(server, rack.getBlockPos());
            }
        } else if (spot.kind() == RackLayout.Kind.HUB) {
            int socket = rack.hubSocketAt(spot);
            if (socket >= 0) {
                NetworkCabling.unscrew(player, rack, socket);
            }
        } else if (spot.kind() == RackLayout.Kind.SCREEN && rack.device(PeripheralBlockEntity.Port.VIDEO) != null
                && player.level().getBlockEntity(rack.device(PeripheralBlockEntity.Port.VIDEO)) instanceof MonitorBlockEntity monitor) {
            Cables.unscrew(player, monitor);
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        ServerRackBlockEntity rack = level.isClientSide ? null : rack(level, pos);
        if (rack == null || Cables.plugIn(player, rack, -1)) {
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        RackLayout.Spot spot = RackLayout.at(rack.getBlockState(), rack.getBlockPos(), hit);
        if (spot == null) {
            Cables.say(player, "rack_point");
            return InteractionResult.CONSUME;
        }
        switch (spot.kind()) {
            case HUB -> rack.describe(player, rack.hubSocketAt(spot));
            case SCREEN -> {
                if (rack.kvm().isEmpty()) {
                    Cables.say(player, "rack_no_kvm");
                } else if (spot.isFront()) {
                    int shelf = RackLayout.selectAt(spot);
                    rack.select(shelf);
                    Cables.click(level, pos, 1.4F);
                    player.displayClientMessage(Component.translatable(rack.server(shelf) == null ? "message.tactcraft.kvm_empty"
                            : "message.tactcraft.kvm_selected", shelf + 1), true);
                }
            }
            case SERVER -> {
                RackServer server = rack.server(spot.shelf());
                if (server == null) {
                    player.displayClientMessage(Component.translatable("message.tactcraft.rack_shelf_empty", spot.shelf() + 1), true);
                } else if (spot.isFront()) {
                    server.press(player, CaseFront.at(server, spot.x(), spot.y()));
                } else {
                    int place = RackLayout.placeAt(spot, server);
                    if (place >= 0 && server.card(place) == CaseBack.Card.READER) {
                        server.takeMemoryCard(player);
                    } else if (place >= 0 && server.network().isPort(place)) {
                        server.network().describe(player, place);
                    }
                }
            }
        }
        return InteractionResult.CONSUME;
    }
}
