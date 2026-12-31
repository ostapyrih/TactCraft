package tactcraft.mod.block;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredItem;
import tactcraft.emulator.EthernetFrame;
import tactcraft.emulator.RunningComputer;
import tactcraft.emulator.ScreenFrame;
import tactcraft.emulator.SerialEvent;
import tactcraft.mod.Registry;
import tactcraft.mod.ethernet.Coax;
import tactcraft.mod.ethernet.Coax.Node;
import tactcraft.mod.ethernet.HubBlock;
import tactcraft.mod.ethernet.NetworkCabling;
import tactcraft.mod.ethernet.NetworkDevice;
import tactcraft.mod.ethernet.TwistedPairs;
import tactcraft.mod.power.MainsPower;

/**
 * The lower half of a server rack. It holds up to four servers, a hub or a switch, and a switch box for the screen, and
 * all of them are connected inside. For its monitor and keyboard it is the computer that is selected.
 */
public final class ServerRackBlockEntity extends BlockEntity implements ScreenSwitch, ComputerHost, NetworkDevice, MainsPower.Appliance {
    /** Every serial or parallel port in a rack has a number below this. */
    public static final int PORTS = CaseBack.SHELF * RackLayout.SERVERS;
    private static final int CHECK_INTERVAL = 10, SCREEN_INTERVAL = 2, WAKE_PATIENCE = 100;

    private final RackServer[] servers = new RackServer[RackLayout.SERVERS];
    private ItemStack hub = ItemStack.EMPTY, kvm = ItemStack.EMPTY;
    private int selected;
    private final Map<PeripheralBlockEntity.Port, BlockPos> devices = new EnumMap<>(PeripheralBlockEntity.Port.class);
    private final MainsPower mains = MainsPower.of(this, this::watts, new MainsPower.Inlet(12, 2, 15.3), this::celsius);
    private final ScreenSender screen = new ScreenSender();
    private final SerialPeer serial = new Ports();
    private boolean dirty;
    private int ticksSinceLoad;
    private boolean hubWorks;
    /** What clients see of the cables. */
    private final Node[] others = new Node[NetworkDevice.PORTS];
    private Coax.Tee tee;

    public ServerRackBlockEntity(BlockPos pos, BlockState state) { super(Registry.SERVER_RACK_ENTITY.get(), pos, state); }

    // ---- What is inside ----

    /** Counted from the top, or null. */
    public RackServer server(int shelf) { return shelf >= 0 && shelf < servers.length ? servers[shelf] : null; }

    public ItemStack hub() { return hub; }

    public ItemStack kvm() { return kvm; }

    /** What goes there, or null for something that does not belong in a rack. */
    static RackLayout.Kind kindOf(ItemStack stack) {
        return stack.is(Registry.SERVER_TOWER.asItem()) ? RackLayout.Kind.SERVER : hubKind(stack) != null ? RackLayout.Kind.HUB
                : stack.is(Registry.KVM.asItem()) ? RackLayout.Kind.SCREEN : null;
    }

    private static HubBlock.Kind hubKind(ItemStack stack) {
        return stack.getItem() instanceof BlockItem item && item.getBlock() instanceof HubBlock block ? block.kind : null;
    }

    public HubBlock.Kind hubKind() { return hubKind(hub); }

    /** Puts something in. Returns false when there is no room. @param shelf the wanted one, or -1 */
    public boolean insert(ItemStack stack, int shelf) {
        RackLayout.Kind kind = kindOf(stack);
        if (kind == RackLayout.Kind.SERVER) {
            int at = shelf >= 0 && servers[shelf] == null ? shelf : Arrays.asList(servers).indexOf(null);
            if (at < 0) {
                return false;
            }
            RackServer server = new RackServer(this, at);
            server.setLevel(level);
            stack.getOrDefault(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA, net.minecraft.world.item.component.CustomData.EMPTY)
                    .loadInto(server, level.registryAccess());
            servers[at] = server;
            server.onLoad();
            if (servers[selected] == null) {
                selected = at;
            }
        } else if (kind == RackLayout.Kind.HUB && hub.isEmpty()) {
            hub = stack.copyWithCount(1);
        } else if (kind == RackLayout.Kind.SCREEN && kvm.isEmpty()) {
            kvm = stack.copyWithCount(1);
        } else {
            return false;
        }
        stack.shrink(1);
        wire();
        changed();
        return true;
    }

    /** Takes something out, a server with all its parts. Cables that went there fall off. */
    public ItemStack remove(RackLayout.Kind kind, int shelf) {
        ItemStack out = ItemStack.EMPTY;
        switch (kind) {
            case SERVER -> {
                RackServer server = servers[shelf];
                if (server != null) {
                    out = server.pack();
                    server.setRemoved();
                    servers[shelf] = null;
                    for (int i = 0; i < servers.length && servers[selected] == null; i++) {
                        selected = i;
                    }
                }
            }
            case HUB -> {
                out = hub;
                for (int i = 0; hubKind() != null && i <= hubKind().sockets; i++) {
                    unplug(i);
                }
                hub = ItemStack.EMPTY;
                pairs().removeHub(worldPosition);
            }
            case SCREEN -> {
                out = kvm;
                kvm = ItemStack.EMPTY;
            }
        }
        wire();
        changed();
        return out;
    }

    /** The rack is gone. */
    void dismantle() {
        for (RackLayout.Kind kind : new RackLayout.Kind[] {RackLayout.Kind.HUB, RackLayout.Kind.SCREEN}) {
            Block.popResource(level, worldPosition, remove(kind, 0));
        }
        for (int i = 0; i < servers.length; i++) {
            Block.popResource(level, worldPosition, remove(RackLayout.Kind.SERVER, i));
        }
        screen.send((ServerLevel) level, worldPosition, null);
    }

    // ---- Life ----

    void serverTick() {
        ticksSinceLoad = Math.min(ticksSinceLoad + 1, WAKE_PATIENCE);
        for (RackServer server : servers) {
            if (server != null) {
                server.serverTick();
            }
        }
        if (level.getGameTime() % CHECK_INTERVAL == 0) {
            wire();
        }
        boolean works = mains.isPresent() || hubWorks && ticksSinceLoad < WAKE_PATIENCE;
        if (hubKind() != null) {
            pairs().setHub(worldPosition, works, hubKind());
        }
        if (works != hubWorks) {
            hubWorks = works;
            changed();
        }
        if (level.getGameTime() % SCREEN_INTERVAL == 0) {
            screen.send((ServerLevel) level, worldPosition, frame());
        }
        if (dirty) {
            dirty = false;
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** Tells clients, once in a tick however much has happened. */
    void changed() {
        setChanged();
        dirty = true;
    }

    private double watts() {
        double watts = hubKind() == null ? 0 : hubKind().watts;
        for (RackServer server : servers) {
            watts += server == null ? 0 : server.mainsWatts();
        }
        return watts;
    }

    private double celsius() {
        return Arrays.stream(servers).filter(server -> server != null).mapToDouble(server -> server.heat().celsius())
                .filter(c -> !Double.isNaN(c)).max().orElse(Double.NaN);
    }

    @Override
    public MainsPower mains() { return mains; }

    // ---- The screen shelf ----

    /** The shelf whose server the people see. */
    public int selected() { return selected; }

    void select(int shelf) {
        selected = shelf;
        changed();
    }

    @Override
    public RackServer selectedComputer() { return kvm.isEmpty() ? null : servers[selected]; }

    @Override
    public Vec3 socket(PeripheralBlockEntity.Port port) {
        return RackLayout.screenSocket(getBlockState().getValue(HorizontalDirectionalBlock.FACING), port);
    }

    @Override
    public BlockPos device(PeripheralBlockEntity.Port port) {
        return kvm.isEmpty() ? null : PeripheralHost.check(level, worldPosition, devices, port);
    }

    @Override
    public boolean attach(PeripheralBlockEntity device) {
        BlockPos other = device(device.port());
        if (kvm.isEmpty() || other != null && !other.equals(device.getBlockPos())) {
            return false;
        }
        devices.put(device.port(), device.getBlockPos());
        return true;
    }

    // ---- As a computer: the one that is selected ----

    @Override
    public UUID computerId() { return selectedComputer() == null ? null : selectedComputer().computerId(); }

    @Override
    public RunningComputer running() { return selectedComputer() == null ? null : selectedComputer().running(); }

    @Override
    public ScreenFrame frame() { return selectedComputer() == null ? null : selectedComputer().frame(); }

    /** Those of the selected server. For all of them see {@link #serialPorts}. */
    @Override
    public SerialPorts serial() { return selectedComputer() == null ? null : selectedComputer().serial(); }

    @Override
    public CaseBack.Card card(int position) { return selectedComputer() == null ? CaseBack.Card.NONE : selectedComputer().card(position); }

    @Override
    public void key(int scanCode) {
        if (selectedComputer() != null) {
            selectedComputer().key(scanCode);
        }
    }

    @Override
    public void paste(String text) {
        if (selectedComputer() != null) {
            selectedComputer().paste(text);
        }
    }

    @Override
    public void togglePower(Player player) {
        if (selectedComputer() != null) {
            selectedComputer().togglePower(player);
        }
    }

    @Override
    public void reset() {
        if (selectedComputer() != null) {
            selectedComputer().reset();
        }
    }

    @Override
    public boolean hasMouse() {
        return level.isClientSide ? Connections.search(level, worldPosition, PeripheralBlockEntity.Port.MOUSE) != null
                : device(PeripheralBlockEntity.Port.MOUSE) != null;
    }

    @Override
    public void mouse(int x, int y, int buttons) {
        if (selectedComputer() != null) {
            selectedComputer().mouse(x, y, buttons);
        }
    }

    @Override
    public void sleep() {
        for (RackServer server : servers) {
            if (server != null) {
                server.sleep();
            }
        }
    }

    // ---- The network ----

    private static final int CARD_STEP = 64;

    /** A card in a rack. Its number is above those of all sockets of the hub, which has the same position. */
    static Node cardNode(BlockPos pos, int shelf, int card) { return new Node(pos, CARD_STEP * (shelf + 1) + card); }

    private TwistedPairs pairs() { return TwistedPairs.of((ServerLevel) level); }

    /** Each server has the socket with its own number, for its first card that fits. */
    private void wire() {
        for (int i = 0; i < servers.length; i++) {
            Node socket = node(i), card = null;
            for (int slot = 0; hubKind() != null && servers[i] != null && slot < CaseBack.CARDS && card == null; slot++) {
                card = servers[i].network().hasRj45(slot) ? cardNode(worldPosition, i, slot) : null;
            }
            if (!java.util.Objects.equals(pairs().other(socket), card)) {
                pairs().pull(socket);
                if (card != null) {
                    pairs().connect(socket, card);
                }
            }
        }
    }

    /** Lets everything fall off a socket that is for people. */
    private void unplug(int socket) {
        if (socket < servers.length) {
            pairs().pull(node(socket));
            return;
        }
        for (ItemStack part; !(part = NetworkCabling.pull((ServerLevel) level, node(socket))).isEmpty(); ) {
            Block.popResource(level, worldPosition, part);
        }
    }

    @Override
    public Node node(int port) { return new Node(worldPosition, port); }

    @Override
    public boolean isHub() { return true; }

    /** Number of the socket for coaxial cable, or -1. */
    public int bnc() { return hubKind() == null ? -1 : hubKind().sockets; }

    @Override
    public boolean hasBnc(int port) { return port >= 0 && port == bnc(); }

    /** Only those that no server has. */
    @Override
    public boolean hasRj45(int port) { return port >= servers.length && port < bnc(); }

    /** The socket under the cross-hair, or -1. */
    public int hubSocketAt(RackLayout.Spot spot) {
        if (hubKind() == null || !spot.isBack()) {
            return -1;
        }
        int free = RackLayout.hubSocketAt(spot, bnc() - servers.length);
        return free < 0 ? bnc() : servers.length + free;
    }

    /** Where a cable leaves a socket, from the corner of this block. Null for one inside. */
    public Vec3 hubSocket(int port) {
        return port < servers.length || port > bnc() ? null
                : RackLayout.hubSocket(getBlockState().getValue(HorizontalDirectionalBlock.FACING), port == bnc() ? -1 : port - servers.length);
    }

    @Override
    public void receive(int port, List<EthernetFrame> frames) {
        RackServer server = port < CARD_STEP ? null : server(port / CARD_STEP - 1);
        if (server != null) {
            server.network().receive(port % CARD_STEP, frames);
        }
    }

    @Override
    public void describe(Player player, int port) {
        Component text;
        if (hubKind() == null) {
            text = Component.translatable("message.tactcraft.rack_no_hub");
        } else if (!hubWorks) {
            text = Component.translatable("message.tactcraft.network_hub_off");
        } else {
            int used = 0;
            for (int i = 0; i < bnc(); i++) {
                used += pairs().other(node(i)) != null ? 1 : 0;
            }
            Coax.State line = Coax.of((ServerLevel) level).state(node(bnc()));
            String key = hubKind() == HubBlock.Kind.SWITCH ? "message.tactcraft.switch_state" : "message.tactcraft.hub_state";
            text = line == Coax.State.NO_TEE ? Component.translatable(key, used, bnc()) : Component.translatable(key + "_coax", used, bnc(),
                    Component.translatable("message.tactcraft.network_" + line.name().toLowerCase(java.util.Locale.ROOT)));
        }
        player.displayClientMessage(text, true);
    }

    @Override
    public void cablesChanged() { changed(); }

    /** Where the cable in a socket goes, for clients. */
    public Node other(int socket) { return others[socket]; }

    public Coax.Tee tee() { return tee; }

    public boolean hubWorks() { return hubWorks; }

    // ---- COM ports ----

    /** The ports of all servers, see {@link CaseBack#SHELF}. */
    public SerialPeer serialPorts() { return serial; }

    /** Hands everything to the server that the number of a port belongs to. */
    final class Ports implements SerialPeer {
        RackServer server(int port) { return ServerRackBlockEntity.this.server(CaseBack.shelfOf(port)); }

        private SerialPorts of(int port) { return port < 0 || server(port) == null ? null : server(port).serial(); }

        @Override
        public DeferredItem<Item> cableItem() { return null; }

        @Override
        public BlockPos position() { return worldPosition; }

        @Override
        public boolean hasPorts() { return Arrays.stream(servers).anyMatch(server -> server != null && server.serial().hasPorts()); }

        /** One has to point at a port here. */
        @Override
        public int free() { return -1; }

        @Override
        public int number(int port) { return of(port) == null ? 0 : of(port).number(CaseBack.onShelf(port)); }

        @Override
        public End cable(int port) { return of(port) == null ? null : of(port).cable(CaseBack.onShelf(port)); }

        @Override
        public void set(int port, End end) {
            if (of(port) != null) {
                of(port).set(CaseBack.onShelf(port), end);
            }
        }

        @Override
        public void receive(int port, List<SerialEvent> events) {
            if (of(port) != null) {
                of(port).receive(CaseBack.onShelf(port), events);
            }
        }

        @Override
        public int linesFrom(int port) { return of(port) == null ? 0 : of(port).linesFrom(CaseBack.onShelf(port)); }
    }

    // ---- Loading and saving ----

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        for (RackServer server : servers) {
            if (server != null) {
                server.setLevel(level);
            }
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        mains.attach();
        for (RackServer server : servers) {
            if (server != null) {
                server.onLoad();
            }
        }
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        sleep();
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        for (RackServer server : servers) {
            if (server != null) {
                server.setRemoved();
            }
        }
        mains.detach();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        mains.save(tag);
        for (int i = 0; i < servers.length; i++) {
            if (servers[i] != null) {
                tag.put("server" + i, servers[i].saveWithoutMetadata(registries));
            }
        }
        tag.put("hub", hub.saveOptional(registries));
        tag.put("kvm", kvm.saveOptional(registries));
        tag.putInt("selected", selected);
        tag.putBoolean("hub_works", hubWorks);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        boolean client = tag.contains("for_client");
        if (!client) {
            mains.load(tag);
        }
        for (int i = 0; i < servers.length; i++) {
            if (!tag.contains("server" + i)) {
                servers[i] = null;
                continue;
            }
            if (servers[i] == null) {
                servers[i] = new RackServer(this, i);
                if (level != null) {
                    servers[i].setLevel(level);
                }
            }
            CompoundTag server = tag.getCompound("server" + i);
            servers[i].loadCustomOnly(server, registries);
            if (client) {
                servers[i].showOn(server.getBoolean("lit"));
            }
        }
        hub = ItemStack.parseOptional(registries, tag.getCompound("hub"));
        kvm = ItemStack.parseOptional(registries, tag.getCompound("kvm"));
        selected = Math.clamp(tag.getInt("selected"), 0, servers.length - 1);
        hubWorks = tag.getBoolean("hub_works");
        if (client) {
            Arrays.fill(others, null);
            for (int i = 0; i < others.length; i++) {
                int socket = i;
                if (tag.contains("socket" + i)) {
                    Node.CODEC.parse(NbtOps.INSTANCE, tag.get("socket" + i)).ifSuccess(node -> others[socket] = node);
                }
            }
            tee = tag.contains("tee") ? Coax.Tee.CODEC.parse(NbtOps.INSTANCE, tag.get("tee")).result().orElse(null) : null;
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("for_client", true);
        for (int i = 0; i < servers.length; i++) {
            if (servers[i] != null) {
                CompoundTag server = servers[i].getUpdateTag(registries);
                server.putBoolean("lit", servers[i].isOn());
                tag.put("server" + i, server);
            }
        }
        tag.put("hub", hub.saveOptional(registries));
        tag.put("kvm", kvm.saveOptional(registries));
        tag.putInt("selected", selected);
        tag.putBoolean("hub_works", hubWorks);
        for (int i = servers.length; i < bnc(); i++) {
            String key = "socket" + i;
            Node other = pairs().other(node(i));
            if (other != null) {
                Node.CODEC.encodeStart(NbtOps.INSTANCE, other).ifSuccess(t -> tag.put(key, t));
            }
        }
        Coax.Tee there = bnc() < 0 ? null : Coax.of((ServerLevel) level).tee(node(bnc()));
        if (there != null) {
            Coax.Tee.CODEC.encodeStart(NbtOps.INSTANCE, there).ifSuccess(t -> tag.put("tee", t));
        }
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
