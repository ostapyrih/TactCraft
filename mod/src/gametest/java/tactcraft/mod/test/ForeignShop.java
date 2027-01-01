package tactcraft.mod.test;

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
import tactcraft.api.TextSocket;

/** A block as another mod would make it, that answers in lines of text and leaves its sockets to TactCraft. It uses nothing but the API. */
@EventBusSubscriber(modid = "tactcraft", bus = EventBusSubscriber.Bus.MOD)
final class ForeignShop extends BlockEntity implements SerialHost, EthernetHost {
    static Block block;
    private static BlockEntityType<ForeignShop> type;

    private final TextSocket text = TextSocket.create(this, "SHOP", new TextSocket.Service() {
        @Override
        public void arrived() {
            heard.add("+" + text.way() + " " + text.caller());
            text.print("Welcome to the shop\n");
        }

        @Override
        public void line(String line) {
            heard.add(line);
            if (line.equals("bye")) {
                text.print("Come again\n");
                text.close();
            } else if (!line.isEmpty()) {
                text.print("Ordered: " + line + "\n");
            }
        }

        @Override
        public void left() { heard.add("-"); }
    });
    private final EthernetSockets network = EthernetSockets.create(this, 2, (socket, arrived) -> { });

    final List<String> heard = new ArrayList<>();

    ForeignShop(BlockPos pos, BlockState state) { super(type, pos, state); }

    @SubscribeEvent
    static void register(RegisterEvent event) {
        event.register(Registries.BLOCK, helper -> helper.register(tactcraft.mod.TactCraft.id("test_shop"),
                block = new Device(BlockBehaviour.Properties.of())));
        event.register(Registries.BLOCK_ENTITY_TYPE, helper -> helper.register(tactcraft.mod.TactCraft.id("test_shop"),
                type = BlockEntityType.Builder.of(ForeignShop::new, block).build(null)));
    }

    @Override
    public SerialSocket serialSocket() { return text; }

    @Override
    public EthernetSockets ethernetSockets() { return network; }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        text.save(tag);
        network.save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        text.load(tag);
        network.load(tag);
    }

    private static final class Device extends Block implements EntityBlock {
        private Device(Properties properties) { super(properties); }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ForeignShop(pos, state); }

        @Override
        public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> wanted) {
            return level.isClientSide ? null : (l, p, s, entity) -> {
                ((ForeignShop) entity).text.tick();
                ((ForeignShop) entity).network.tick();
            };
        }

        @Override
        protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                                  InteractionHand hand, BlockHitResult hit) {
            return !level.isClientSide && level.getBlockEntity(pos) instanceof ForeignShop device
                    && (device.network.use(player, stack, hit.getLocation()) || device.text.use(player, stack))
                    ? ItemInteractionResult.SUCCESS : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        @Override
        protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
            if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof ForeignShop device) {
                device.text.remove();
                device.network.remove();
            }
            super.onRemove(state, level, pos, next, moved);
        }
    }
}
