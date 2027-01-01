package tactcraft.mod.ethernet;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import tactcraft.api.EthernetSockets;
import tactcraft.api.SocketPlace;
import tactcraft.emulator.EthernetFrame;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.SocketLayout;
import tactcraft.mod.ethernet.Coax.Node;
import tactcraft.mod.ethernet.Coax.State;

/** The network sockets of a block of another mod. */
public final class ForeignEthernet implements EthernetSockets, NetworkDevice {
    private final BlockEntity owner;
    /** Null when the layout finds them. */
    private final List<SocketPlace> places;
    private final SocketLayout layout;
    private final int count;
    private final Device device;
    private final long[] received, sent;
    /** Frames of this tick, so that two devices that answer at once do not call each other for ever. */
    private final List<List<byte[]>> waiting = new ArrayList<>();

    public ForeignEthernet(BlockEntity owner, int count, Device device) { this(owner, count, null, device); }

    public ForeignEthernet(BlockEntity owner, List<SocketPlace> places, Device device) { this(owner, places.size(), List.copyOf(places), device); }

    private ForeignEthernet(BlockEntity owner, int count, List<SocketPlace> places, Device device) {
        if (count < 1 || count > MOST) {
            throw new IllegalArgumentException(count + " sockets");
        }
        this.owner = owner;
        this.count = count;
        this.places = places;
        this.device = device;
        layout = places == null ? new SocketLayout(owner) : null;
        received = new long[count];
        sent = new long[count];
        for (int i = 0; i < count; i++) {
            waiting.add(new ArrayList<>());
        }
    }

    public boolean isPlacedByLayout() { return layout != null; }

    public int count() { return count; }

    private TwistedPairs pairs() { return TwistedPairs.of((ServerLevel) owner.getLevel()); }

    private State state(int socket) { return pairs().other(node(socket)) == null ? State.NO_TEE : pairs().state(node(socket)); }

    @Override
    public List<SocketPlace> places() {
        return places != null ? places : IntStream.range(0, count).mapToObj(i -> layout.place(SocketLayout.Kind.RJ45, i)).toList();
    }

    @Override
    public Link link(int socket) {
        return switch (state(socket)) {
            case GOOD -> Link.GOOD;
            case NO_TEE -> Link.NO_CABLE;
            case HUB_OFF -> Link.HUB_OFF;
            default -> Link.BAD_NETWORK;
        };
    }

    @Override
    public boolean areJoined(int a, int b) {
        return link(a) == Link.GOOD && link(b) == Link.GOOD && pairs().areJoined(node(a), node(b));
    }

    @Override
    public void send(int socket, List<byte[]> frames) {
        for (byte[] frame : frames) {
            if (frame.length < SMALLEST_FRAME || frame.length > LARGEST_FRAME) {
                throw new IllegalArgumentException("a frame of " + frame.length + " bytes");
            }
        }
        if (!frames.isEmpty() && link(socket) == Link.GOOD
                && pairs().send(node(socket), frames.stream().map(frame -> new EthernetFrame(0, frame.clone())).toList())) {
            sent[socket] += bytes(frames);
            owner.setChanged();
        }
    }

    private static long bytes(List<byte[]> frames) { return frames.stream().mapToLong(frame -> frame.length).sum(); }

    @Override
    public long bytesReceived(int socket) { return received[socket]; }

    @Override
    public long bytesSent(int socket) { return sent[socket]; }

    @Override
    public boolean use(Player player, ItemStack stack, Vec3 where) {
        boolean cable = stack.is(Registry.NETWORK_UTP_CABLE.get());
        if (!cable && !stack.is(Registry.SCREWDRIVER.get())) {
            return false;
        }
        List<SocketPlace> places = places();
        int nearest = 0;
        for (int i = 1; i < count; i++) {
            nearest = distance(where, places.get(i)) < distance(where, places.get(nearest)) ? i : nearest;
        }
        if (cable) {
            NetworkCabling.use(player, stack, this, nearest);
        }
        return cable || NetworkCabling.unscrew(player, this, nearest);
    }

    private double distance(Vec3 where, SocketPlace socket) {
        return where.distanceToSqr(Vec3.atLowerCornerOf(owner.getBlockPos()).add(socket.at(owner.getBlockState())));
    }

    @Override
    public void tick() {
        for (int i = 0; i < count; i++) {
            List<byte[]> frames = waiting.get(i);
            if (!frames.isEmpty()) {
                waiting.set(i, new ArrayList<>());
                received[i] += bytes(frames);
                owner.setChanged();
                device.received(i, frames);
            }
        }
    }

    @Override
    public void remove() {
        for (int i = 0; i < count; i++) {
            if (pairs().pull(node(i))) {
                Cables.drop(owner.getLevel(), owner.getBlockPos(), Registry.NETWORK_UTP_CABLE);
            }
        }
    }

    @Override
    public void save(CompoundTag tag) {
        tag.putLongArray("ethernet_received", received);
        tag.putLongArray("ethernet_sent", sent);
    }

    @Override
    public void load(CompoundTag tag) {
        load(tag.getLongArray("ethernet_received"), received);
        load(tag.getLongArray("ethernet_sent"), sent);
    }

    private static void load(long[] saved, long[] counters) { System.arraycopy(saved, 0, counters, 0, Math.min(saved.length, counters.length)); }

    // ---- For the network ----

    @Override
    public Node node(int port) { return new Node(owner.getBlockPos(), port); }

    @Override
    public boolean hasBnc(int port) { return false; }

    @Override
    public boolean hasRj45(int port) { return port >= 0 && port < count; }

    @Override
    public void cablesChanged() { device.cablesChanged(); }

    @Override
    public void describe(Player player, int port) {
        State state = state(port);
        player.displayClientMessage(state == State.GOOD
                ? Component.translatable("message.tactcraft.network_hub", pairs().computers(node(port)))
                : text(port, state), true);
    }

    /** What a network carries in a tick is the most that can wait here, since every tick empties it. */
    @Override
    public void receive(int port, List<EthernetFrame> frames) {
        List<byte[]> queue = waiting.get(port);
        if (bytes(queue) < EthernetFrame.BITS_PER_SECOND / 8 / 20) {
            frames.forEach(frame -> queue.add(frame.data().clone()));
        }
    }
}
