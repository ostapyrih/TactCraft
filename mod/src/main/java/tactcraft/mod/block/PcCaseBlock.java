package tactcraft.mod.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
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
import tactcraft.mod.sound.AudioCables;
import tactcraft.mod.tv.AvCables;
import tactcraft.mod.Registry;
import tactcraft.mod.computer.CaseType;
import tactcraft.mod.computer.FloppyItem;
import tactcraft.mod.computer.MemoryCardItem;
import tactcraft.mod.ethernet.NetworkCabling;

/**
 * The computer itself. An empty hand presses the switch or the lever of a drive it points at, or takes a floppy
 * that sticks out. A screwdriver opens the case. With electricity, sneaking takes the mains plug.
 */
public final class PcCaseBlock extends FacingBlock implements EntityBlock {
    /** Of the case of an XT. A monitor sinks this deep into the block above, also on an AT, which is only a little higher. */
    public static final double HEIGHT = 5.35;
    public static final BooleanProperty ON = BooleanProperty.create("on");
    public static final BooleanProperty DISK = BooleanProperty.create("disk");

    private static final MapCodec<PcCaseBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(propertiesCodec(),
            Codec.STRING.xmap(CaseType::valueOf, CaseType::name).fieldOf("type").forGetter(PcCaseBlock::type)).apply(i, PcCaseBlock::new));

    private final CaseType type;
    private final double height;
    private final VoxelShape[] shapes;

    public PcCaseBlock(Properties properties, CaseType type) {
        super(properties);
        this.type = type;
        height = type == CaseType.XT ? HEIGHT : type == CaseType.AT ? 5.72 : 15.7;
        shapes = type.isTower() ? shapes(3, 0, 0, 13, height, 15.4) : shapes(0.5, 0, 0, 15.5, height, 15.4);
        registerDefaultState(defaultBlockState().setValue(ON, false).setValue(DISK, false));
    }

    public CaseType type() { return type; }

    /** Whether a monitor on top reaches down into this block. */
    public boolean isFlat() { return !type.isTower(); }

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
        VoxelShape shape = shapes[state.getValue(FACING).get2DDataValue()];
        BlockState above = level.getBlockState(pos.above());
        if (above.getBlock() instanceof MonitorBlock && above.getValue(MonitorBlock.ON_CASE)) {
            shape = Shapes.or(shape, above.getShape(level, pos.above(), context).move(0, 1, 0));
        }
        return shape;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapes[state.getValue(FACING).get2DDataValue()];
    }

    /**
     * The light thread asks this. By default it would call getShape, which reads the block above, and reading
     * blocks from that thread can freeze a server that is stopping.
     */
    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) { return true; }

    boolean hitsMonitor(BlockPos pos, BlockHitResult hit) {
        return hit.getLocation().y - pos.getY() > height / 16 + 1e-4;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        boolean screwdriver = stack.is(Registry.SCREWDRIVER.get());
        boolean kvm = stack.is(Registry.KVM_CABLE.get()), cable = kvm || stack.is(Registry.VIDEO_CABLE.get()) || stack.is(Registry.VGA_CABLE.get());
        if (hitsMonitor(pos, hit)) {
            // As if the monitor had been clicked.
            return level.getBlockState(pos.above()).useItemOn(stack, level, player, hand, hit.withPosition(pos.above()));
        }
        boolean serial = stack.is(Registry.SERIAL_CABLE.get()) || stack.is(Registry.PHONE_DATA_CABLE.get());
        boolean adapter = stack.is(Registry.ADAPTER.get()) || stack.is(Registry.SERIAL_RJ45_CABLE.get());
        boolean parallel = stack.is(Registry.PARALLEL_CABLE.get());
        boolean network = NetworkCabling.isPart(stack);
        boolean card = stack.getItem() instanceof MemoryCardItem, coax = stack.is(Registry.COAX_CABLE.get()), av = stack.is(Registry.AV_CABLE.get()), sound = AudioCables.isCable(stack);
        if (!screwdriver && !cable && !adapter && !serial && !parallel && !network && !card && !coax && !av && !sound && !stack.is(Registry.TAPE_CASSETTE.get()) && !(stack.getItem() instanceof FloppyItem)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PcCaseBlockEntity computer) {
            int port = CaseBack.at(level, hit);
            if (screwdriver) {
                if (type == CaseType.SERVER && player.isSecondaryUseActive() && !computer.isOn()) {
                    player.getInventory().placeItemBackInInventory(computer.pack());  // as it is, for a rack
                    level.removeBlock(pos, false);
                } else if (!Cables.unscrew(player, computer, port)) {
                    player.openMenu(computer, pos);
                }
            } else if (adapter) {
                Cables.useAdapter(player, stack, computer, port);
            } else if (serial) {
                Cables.useSerialCable(player, stack, computer, port);
            } else if (parallel) {
                Cables.useParallelCable(player, stack, computer, port);
            } else if (network) {
                if (Cables.isWrongPort(computer, port, CaseBack.Card.ETHERNET, CaseBack.Card.NE2000)) {
                    Cables.say(player, "wrong_port");
                } else {
                    NetworkCabling.use(player, stack, computer.network(), port);
                }
            } else if (sound) {
                AudioCables.use(player, stack, computer, port);
            } else if (av) {
                AvCables.use(player, stack, computer, port);
            } else if (coax) {
                if (Cables.isWrongPort(computer, port, CaseBack.Card.WAVELAN)) {
                    Cables.say(player, "wrong_port");
                } else if (computer.network().hasAntennaSocket(port) || computer.network().freeAntennaSocket() >= 0) {
                    Cables.useCoax(player, stack, pos, port);
                } else {
                    Cables.say(player, "no_antenna_port");
                }
            } else if (stack.is(Registry.TAPE_CASSETTE.get())) {
                computer.insertTape(player, stack);
            } else if (card) {
                computer.insertMemoryCard(player, stack);
            } else if (kvm) {
                Cables.useKvmCable(player, stack, computer);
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
            if (Cables.plugIn(player, computer, port)) {
                return InteractionResult.CONSUME;
            }
            if (computer.serial().hasSeveral(port)) {
                computer.press(player, null);
            } else if (computer.network().isPort(port)) {
                computer.network().describe(player, port);
            } else if (port >= 0 && port < CaseBack.CARDS && computer.card(port) == CaseBack.Card.READER) {
                computer.takeMemoryCard(player);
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
        if (!(event.getLevel().getBlockState(pos).getBlock() instanceof PcCaseBlock pcCase) || !pcCase.hitsMonitor(pos, event.getHitVec())) {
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
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (!level.isClientSide && placer instanceof Player player) {
            PcCaseBlockEntity.forget(player, stack);
        }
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
