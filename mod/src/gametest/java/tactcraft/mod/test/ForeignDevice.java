package tactcraft.mod.test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import tactcraft.api.EthernetHost;
import tactcraft.api.EthernetSockets;
import tactcraft.api.SerialHost;
import tactcraft.api.SerialSocket;
import tactcraft.api.SocketPlace;

/** A block as another mod would make it, whose own model shows a serial port and two network sockets. It uses nothing but the API. */
@EventBusSubscriber(modid = "tactcraft", bus = EventBusSubscriber.Bus.MOD)
final class ForeignDevice extends BlockEntity implements SerialHost, EthernetHost {
    static final double SERIAL_X = 3, FIRST_X = 8, SECOND_X = 13, HEIGHT = 4;

    static Block block;
    private static BlockEntityType<ForeignDevice> type;

    private final SerialSocket serial = SerialSocket.create(this, SocketPlace.back(SERIAL_X, HEIGHT), new SerialSocket.Device() {
        @Override
        public void received(byte[] characters) { heard.append(new String(characters, StandardCharsets.US_ASCII)); }

        @Override
        public boolean isReady() { return ready; }
    });
    private final EthernetSockets network = EthernetSockets.create(this,
            List.of(SocketPlace.back(FIRST_X, HEIGHT), SocketPlace.back(SECOND_X, HEIGHT)), (socket, arrived) -> this.frames.addAll(arrived));

    final StringBuilder heard = new StringBuilder();
    final List<byte[]> frames = new ArrayList<>();
    boolean ready = true;

    ForeignDevice(BlockPos pos, BlockState state) { super(type, pos, state); }

    @SubscribeEvent
    static void register(RegisterEvent event) {
        event.register(Registries.BLOCK, helper -> helper.register(tactcraft.mod.TactCraft.id("test_foreign"),
                block = new Device(BlockBehaviour.Properties.of())));
        event.register(Registries.BLOCK_ENTITY_TYPE, helper -> helper.register(tactcraft.mod.TactCraft.id("test_foreign"),
                type = BlockEntityType.Builder.of(ForeignDevice::new, block).build(null)));
    }

    @Override
    public SerialSocket serialSocket() { return serial; }

    @Override
    public EthernetSockets ethernetSockets() { return network; }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        serial.save(tag);
        network.save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        serial.load(tag);
        network.load(tag);
    }

    private static final class Device extends Block implements EntityBlock {
        private Device(Properties properties) { super(properties); }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ForeignDevice(pos, state); }

        @Override
        public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> wanted) {
            return level.isClientSide ? null : (l, p, s, entity) -> {
                ((ForeignDevice) entity).serial.tick();
                ((ForeignDevice) entity).network.tick();
            };
        }

        @Override
        protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                                  InteractionHand hand, BlockHitResult hit) {
            return !level.isClientSide && level.getBlockEntity(pos) instanceof ForeignDevice device
                    && (device.network.use(player, stack, hit.getLocation()) || device.serial.use(player, stack))
                    ? ItemInteractionResult.SUCCESS : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        @Override
        protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
            if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof ForeignDevice device) {
                device.serial.remove();
                device.network.remove();
            }
            super.onRemove(state, level, pos, next, moved);
        }
    }
}
