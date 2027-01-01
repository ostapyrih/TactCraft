package tactcraft.mod.ethernet;

import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import tactcraft.mod.Registry;
import tactcraft.mod.ethernet.Coax.Node;
import tactcraft.mod.ethernet.Coax.State;
import tactcraft.mod.ethernet.Coax.Tee;
import tactcraft.mod.power.MainsPower;

/** A hub or a switch: sockets for twisted pair and one for coaxial cable. {@link TwistedPairs} does its work. */
public final class HubBlockEntity extends BlockEntity implements NetworkDevice, MainsPower.Appliance {
    private static final int CHECK_INTERVAL = 20;
    /** After a chunk loads, its power network needs a moment. */
    private static final int WAKE_PATIENCE = 100;

    private final MainsPower mains;
    private int ticksSinceLoad;
    /** What clients see. */
    private final Node[] others = new Node[NetworkDevice.PORTS - 1];
    private Tee tee;

    public HubBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.HUB_ENTITY.get(), pos, state);
        mains = MainsPower.of(this, () -> HubBlock.kind(getBlockState()).watts, new MainsPower.Inlet(3, 2, 14.4,
                HubBlock.kind(state) == HubBlock.Kind.HUB ? MainsPower.Plug.DC_12 : MainsPower.Plug.DC_21));
    }

    @Override
    public MainsPower mains() { return mains; }

    @Override
    public Node node(int port) { return new Node(worldPosition, port); }

    @Override
    public boolean hasBnc(int port) { return port == bnc(); }

    @Override
    public boolean hasRj45(int port) { return port >= 0 && port < sockets(); }

    @Override
    public boolean isHub() { return true; }

    /** How many sockets there are for twisted pair. */
    public int sockets() { return HubBlock.kind(getBlockState()).sockets; }

    /** Number of the socket for coaxial cable. */
    public int bnc() { return sockets(); }

    private boolean isSwitch() { return HubBlock.kind(getBlockState()) == HubBlock.Kind.SWITCH; }

    private TwistedPairs pairs() { return TwistedPairs.of((ServerLevel) level); }

    void serverTick() {
        boolean on = getBlockState().getValue(HubBlock.ON);
        boolean waiting = ticksSinceLoad < WAKE_PATIENCE;
        if (waiting) {
            ticksSinceLoad++;
        }
        if (mains.isPresent() != on && !(on && waiting)) {
            on = !on;
            level.setBlock(worldPosition, getBlockState().setValue(HubBlock.ON, on), Block.UPDATE_CLIENTS);
        }
        pairs().setHub(worldPosition, on, HubBlock.kind(getBlockState()));
        if (level.getGameTime() % CHECK_INTERVAL == 0) {
            for (int i = 0; i < sockets(); i++) {
                Node other = pairs().other(node(i));
                if (other != null && level.isLoaded(other.pos()) && NetworkDevice.at(level, other.pos()) == null) {
                    pairs().pull(other);
                }
            }
        }
    }

    void disconnectAll() {
        for (int i = 0; i <= bnc(); i++) {
            for (ItemStack part; !(part = NetworkCabling.pull((ServerLevel) level, node(i))).isEmpty(); ) {
                Block.popResource(level, worldPosition, part);
            }
        }
        pairs().removeHub(worldPosition);
    }

    @Override
    public void describe(Player player, int port) {
        if (isSwitch() && port >= 0 && getBlockState().getValue(HubBlock.ON)) {
            describeSocket(player, port);
            return;
        }
        int used = 0;
        for (int i = 0; i < sockets(); i++) {
            used += pairs().other(node(i)) != null ? 1 : 0;
        }
        State line = Coax.of((ServerLevel) level).state(node(bnc()));
        Component text = !getBlockState().getValue(HubBlock.ON) ? Component.translatable("message.tactcraft.network_hub_off")
                : line == State.NO_TEE ? Component.translatable(isSwitch() ? "message.tactcraft.switch_state" : "message.tactcraft.hub_state", used, sockets())
                : Component.translatable(isSwitch() ? "message.tactcraft.switch_state_coax" : "message.tactcraft.hub_state_coax", used, sockets(),
                        Component.translatable("message.tactcraft.network_" + line.name().toLowerCase(java.util.Locale.ROOT)));
        player.displayClientMessage(text, true);
    }

    private void describeSocket(Player player, int port) {
        Node here = node(port);
        String name = port == bnc() ? "BNC" : String.valueOf(port + 1);
        if (!pairs().isUsed(here)) {
            player.displayClientMessage(Component.translatable("message.tactcraft.switch_socket_free", name), true);
            return;
        }
        TwistedPairs.Traffic traffic = pairs().traffic(here);
        player.displayClientMessage(Component.translatable(pairs().forwards(here) ? "message.tactcraft.switch_socket" : "message.tactcraft.switch_socket_spare",
                name, traffic.in / 1024, traffic.out / 1024, traffic.lost), true);
    }

    @Override
    public void cablesChanged() {
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    // ---- For clients ----

    /** Where the cable in a socket goes, or null. */
    public Node other(int socket) { return others[socket]; }

    public Tee tee() { return tee; }

    @Override
    public void onLoad() {
        super.onLoad();
        mains.attach();
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        mains.detach();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        mains.save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (!tag.contains("for_client")) {
            mains.load(tag);
            return;
        }
        Arrays.fill(others, null);
        for (int i = 0; i < others.length; i++) {
            int socket = i;
            if (tag.contains("socket" + i)) {
                Node.CODEC.parse(NbtOps.INSTANCE, tag.get("socket" + i)).ifSuccess(node -> others[socket] = node);
            }
        }
        tee = tag.contains("tee") ? Tee.CODEC.parse(NbtOps.INSTANCE, tag.get("tee")).result().orElse(null) : null;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("for_client", true);
        for (int i = 0; i < sockets(); i++) {
            String key = "socket" + i;
            Node other = pairs().other(node(i));
            if (other != null) {
                Node.CODEC.encodeStart(NbtOps.INSTANCE, other).ifSuccess(t -> tag.put(key, t));
            }
        }
        Tee there = Coax.of((ServerLevel) level).tee(node(bnc()));
        if (there != null) {
            Tee.CODEC.encodeStart(NbtOps.INSTANCE, there).ifSuccess(t -> tag.put("tee", t));
        }
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
