package tactcraft.mod.ethernet;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import tactcraft.emulator.EthernetFrame;
import tactcraft.mod.ethernet.Coax.Node;
import tactcraft.mod.ethernet.Coax.State;
import tactcraft.mod.ethernet.HubBlock.Kind;

/**
 * The twisted pair cabling (10BASE-T) of one dimension and its hubs. A cable has two ends, and one of them goes into a
 * hub, which repeats what it hears to all others, also onto a line of {@link Coax}, or to a switch, which passes frames on
 * only to where their receiver is. Hubs and switches work without their chunk.
 */
public final class TwistedPairs extends SavedData {
    /** Rules of 10BASE-T, a metre being a block. */
    public static final int LONGEST_CABLE = 100, MOST_HUBS = 4;
    /** What a switch keeps for each socket, 64 kilobytes. */
    private static final int SWITCH_MEMORY = 65_536, MOST_ADDRESSES = 1024;

    /**
     * All cards that hear each other, over cables of any kind. They share ten megabits. Sockets of switches listen, too.
     *
     * @param state GOOD, or what is wrong with the way the hubs are joined
     */
    public static final class Domain {
        private final Set<Node> cards = new HashSet<>(), switches = new HashSet<>();
        private final Set<BlockPos> hubs = new HashSet<>();
        private Network network;
        private State state = State.GOOD;
        private long tick;
        private int bytes;

        public Set<Node> cards() { return cards; }

        public State state() { return state; }

        /** Whether there is still time for this much in the tick. */
        boolean carries(int size, long now) {
            if (tick != now) {
                tick = now;
                bytes = 0;
            }
            if (bytes + size > EthernetFrame.BITS_PER_SECOND / 8 / 20) {
                return false;
            }
            bytes += size;
            return true;
        }

        private void add(Node node, boolean isSwitch) { (isSwitch ? switches : cards).add(node); }
    }

    /** What went through a socket of a switch since the server started. */
    public static final class Traffic {
        public long in, out, lost;
        private final ArrayDeque<EthernetFrame> waiting = new ArrayDeque<>();
        private int bytesWaiting;
    }

    /** Domains that switches join. A cable too many does no harm: like real switches, they keep it for the day another one breaks. */
    private static final class Network {
        private final Set<Domain> domains = new HashSet<>();
        /** Sockets of switches that pass frames on. The others would make a ring. */
        private final Set<Node> forwarding = new HashSet<>();
        /** Behind which socket of a switch an address was last seen. */
        private final Map<BlockPos, Map<Long, Node>> learned = new HashMap<>();
    }

    private record Hub(boolean works, Kind kind) {
        static final Hub NONE = new Hub(false, Kind.HUB);
    }

    private record Cable(Node a, Node b) {
        static final Codec<Cable> CODEC = RecordCodecBuilder.create(i -> i.group(
                Node.CODEC.fieldOf("a").forGetter(Cable::a), Node.CODEC.fieldOf("b").forGetter(Cable::b)).apply(i, Cable::new));
    }

    private static final Factory<TwistedPairs> FACTORY = new Factory<>(TwistedPairs::new, TwistedPairs::load);

    /** Both directions. */
    private final Map<Node, Node> cables = new HashMap<>();
    /** All hubs with a cable, and whether they work. */
    private final Map<BlockPos, Hub> hubs = new HashMap<>();
    private final Map<Node, Traffic> traffic = new HashMap<>();
    private final Map<Node, Domain> domains = new HashMap<>();
    /** Those that a hub is in, or that end at it because it is off. */
    private final Map<BlockPos, Set<Domain>> around = new HashMap<>();
    private ServerLevel level;

    public static TwistedPairs of(ServerLevel level) {
        TwistedPairs pairs = level.getDataStorage().computeIfAbsent(FACTORY, "tactcraft_twisted_pairs");
        pairs.level = level;
        return pairs;
    }

    /** The other end of the cable in this socket, or null. */
    public Node other(Node node) { return cables.get(node); }

    public void setHub(BlockPos pos, boolean works, Kind kind) {
        Hub now = new Hub(works, kind);
        if (!now.equals(hubs.put(pos.immutable(), now))) {
            changed(new Node(pos, 0));
        }
    }

    public void removeHub(BlockPos pos) {
        traffic.keySet().removeIf(node -> node.pos().equals(pos));
        if (hubs.remove(pos) != null) {
            changed(new Node(pos, 0));
        }
    }

    public void connect(Node a, Node b) {
        cables.put(a, b);
        cables.put(b, a);
        changed(a, b);
        tell(a);
        tell(b);
    }

    /** Takes a cable out at both ends. Returns false when there is none. */
    public boolean pull(Node node) {
        Node other = cables.remove(node);
        if (other == null) {
            return false;
        }
        cables.remove(other);
        changed(node, other);
        tell(node);
        tell(other);
        return true;
    }

    private void tell(Node node) {
        if (level.isLoaded(node.pos()) && NetworkDevice.at(level, node.pos()) instanceof NetworkDevice device) {
            device.cablesChanged();
        }
    }

    private void changed(Node... nodes) {
        setDirty();
        forget(List.of(nodes));
    }

    /** Something is different at these places: all networks there must be followed anew. The others in the world do not notice. */
    void forget(Collection<Node> nodes) {
        ArrayDeque<Domain> todo = new ArrayDeque<>();
        for (Node node : nodes) {
            find(node, todo);
        }
        while (!todo.isEmpty()) {
            Domain old = todo.remove();
            old.cards.forEach(card -> domains.remove(card, old));
            old.switches.forEach(socket -> domains.remove(socket, old));
            old.hubs.forEach(hub -> around.computeIfPresent(hub, (pos, there) -> there.remove(old) && there.isEmpty() ? null : there));
            old.switches.forEach(socket -> find(socket, todo));
        }
    }

    /** Everything that is known about the cards or sockets of one block. */
    private void find(Node node, ArrayDeque<Domain> found) {
        found.addAll(around.getOrDefault(node.pos(), Set.of()));
        for (int port = 0; port < NetworkDevice.PORTS; port++) {
            Domain domain = domains.get(new Node(node.pos(), port));
            if (domain != null) {
                found.add(domain);
            }
        }
    }

    // ---- Who hears whom ----

    /** How a card is connected. A cable in the RJ-45 socket is used before the BNC socket. */
    public State state(Node card) {
        Node hub = cables.get(card);
        if (hub != null) {
            return hub(hub.pos()).works ? domain(card).state : State.HUB_OFF;
        }
        State state = Coax.of(level).state(card);
        return state == State.GOOD ? domain(card).state : state;
    }

    /** All that a card reaches, itself included. Only for a card whose own cable works. */
    public Domain domain(Node card) {
        Domain domain = domains.get(card);
        if (domain == null) {
            domain = follow(card);
            for (Node member : domain.cards) {
                domains.put(member, domain);
            }
            for (Node member : domain.switches) {
                domains.put(member, domain);
            }
            for (BlockPos hub : domain.hubs) {
                around.computeIfAbsent(hub, pos -> new HashSet<>()).add(domain);
            }
        }
        return domain;
    }

    private Hub hub(BlockPos pos) { return hubs.getOrDefault(pos, Hub.NONE); }

    /** The cards of servers in a rack share a block with its hub. Their numbers are higher than those of its sockets. */
    private boolean isSwitch(Node node) { return isHub(node) && hub(node.pos()).kind == Kind.SWITCH; }

    private boolean isHub(Node node) { return node.port() < NetworkDevice.PORTS && hubs.containsKey(node.pos()); }

    /** Whether something is plugged in here. */
    public boolean isUsed(Node node) { return cables.containsKey(node) || Coax.of(level).state(node) != State.NO_TEE; }

    /** How many cards a card can reach, itself included. */
    public int computers(Node card) { return network(domain(card)).domains.stream().mapToInt(domain -> domain.cards.size()).sum(); }

    public boolean areJoined(Node a, Node b) { return network(domain(a)) == network(domain(b)); }

    /** Whether this socket of a switch passes frames on. */
    public boolean forwards(Node socket) { return leadsSomewhere(socket) && network(domain(socket)).forwarding.contains(socket); }

    private boolean leadsSomewhere(Node socket) { return cables.containsKey(socket) || Coax.of(level).state(socket) == State.GOOD; }

    public Traffic traffic(Node socket) { return traffic.computeIfAbsent(socket, s -> new Traffic()); }

    /** Goes from switch to switch, so that there is exactly one way to each domain. */
    private Network network(Domain start) {
        if (start.network != null) {
            return start.network;
        }
        if (start.state != State.GOOD) {
            start.network = new Network();
            start.network.domains.add(start);
            return start.network;
        }
        Set<Domain> all = new HashSet<>(Set.of(start));
        Set<BlockPos> switches = new HashSet<>();
        ArrayDeque<Domain> todo = new ArrayDeque<>(all);
        while (!todo.isEmpty()) {
            for (Node socket : todo.remove().switches) {
                if (switches.add(socket.pos())) {
                    for (Domain other : ways(socket.pos()).values()) {
                        if (all.add(other)) {
                            todo.add(other);
                        }
                    }
                }
            }
        }
        Network network = new Network();
        network.domains.addAll(all);
        all.forEach(domain -> domain.network = network);
        if (switches.isEmpty()) {
            return network;
        }
        // The same switch is always the first, whoever asks.
        ArrayDeque<BlockPos> next = new ArrayDeque<>(List.of(Collections.min(switches)));
        Set<BlockPos> reached = new HashSet<>(next);
        Set<Domain> served = new HashSet<>();
        while (!next.isEmpty()) {
            ways(next.remove()).forEach((socket, domain) -> {
                if (!served.add(domain)) {
                    return;
                }
                network.forwarding.add(socket);
                domain.switches.stream().sorted(Comparator.comparing(Node::pos).thenComparing(Node::port)).forEach(other -> {
                    if (reached.add(other.pos())) {
                        network.forwarding.add(other);
                        next.add(other.pos());
                    }
                });
            });
        }
        return network;
    }

    /** What the sockets of a switch lead to, as far as it works. */
    private Map<Node, Domain> ways(BlockPos pos) {
        Map<Node, Domain> ways = new LinkedHashMap<>();
        for (int port = 0; port <= Kind.SWITCH.sockets; port++) {
            Node socket = new Node(pos, port);
            if (hub(pos).works && leadsSomewhere(socket)) {
                Domain domain = domain(socket);
                if (domain.state == State.GOOD) {
                    ways.put(socket, domain);
                }
            }
        }
        return ways;
    }

    // ---- Frames ----

    /** Passes frames to all others. Only for a card whose network works. Returns false when there is no time left for them. */
    boolean send(Node from, List<EthernetFrame> frames) {
        Domain network = domain(from);
        int bytes = frames.stream().mapToInt(frame -> frame.data().length + EthernetFrame.OVERHEAD).sum();
        if (!network.carries(bytes, level.getGameTime())) {
            return false;
        }
        deliver(network, from, frames);
        return true;
    }

    private void deliver(Domain domain, Node from, List<EthernetFrame> frames) {
        for (Node node : domain.cards()) {
            if (!node.equals(from) && level.isLoaded(node.pos()) && NetworkDevice.at(level, node.pos()) instanceof NetworkDevice other) {
                other.receive(node.port(), frames);
            }
        }
        for (Node socket : domain.switches) {
            if (!socket.equals(from) && forwards(socket)) {
                frames.forEach(frame -> pass(socket, frame));
            }
        }
    }

    /** A switch heard a frame at a socket. */
    private void pass(Node in, EthernetFrame frame) {
        Network network = network(domain(in));
        traffic(in).in += frame.data().length;
        Map<Long, Node> learned = network.learned.computeIfAbsent(in.pos(), pos -> new HashMap<>());
        if (learned.size() >= MOST_ADDRESSES) {
            learned.clear();
        }
        learned.put(address(frame, 6), in);
        boolean forMany = (frame.data()[0] & 1) != 0;
        Node known = forMany ? null : learned.get(address(frame, 0));
        if (known != null) {
            if (!known.equals(in)) {
                put(known, frame);
            }
            return;
        }
        for (int port = 0; port <= Kind.SWITCH.sockets; port++) {
            Node out = new Node(in.pos(), port);
            if (port != in.port() && network.forwarding.contains(out)) {
                put(out, frame);
            }
        }
    }

    private static long address(EthernetFrame frame, int at) {
        long address = 0;
        for (int i = 0; i < 6; i++) {
            address = address << 8 | frame.data()[at + i] & 0xFF;
        }
        return address;
    }

    /** Out of a socket of a switch at once, or as soon as there is time for it. */
    private void put(Node out, EthernetFrame frame) {
        Traffic there = traffic(out);
        int size = frame.data().length + EthernetFrame.OVERHEAD;
        if (there.waiting.isEmpty() && domain(out).carries(size, level.getGameTime())) {
            there.out += frame.data().length;
            deliver(domain(out), out, List.of(frame));
        } else if (there.bytesWaiting + size <= SWITCH_MEMORY) {
            there.waiting.add(frame);
            there.bytesWaiting += size;
        } else {
            there.lost++;
        }
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                tick(level);
            }
        });
    }

    /** Once in a tick: what switches keep goes on. */
    private static void tick(ServerLevel level) {
        TwistedPairs pairs = level.getDataStorage().get(FACTORY, "tactcraft_twisted_pairs");
        if (pairs == null) {
            return;
        }
        pairs.level = level;
        for (Node out : List.copyOf(pairs.traffic.keySet())) {
            Traffic there = pairs.traffic.get(out);
            if (there == null || there.waiting.isEmpty()) {
                continue;
            }
            if (!pairs.forwards(out)) {  // somebody pulled the cable
                there.lost += there.waiting.size();
                there.waiting.clear();
                there.bytesWaiting = 0;
            }
            List<EthernetFrame> now = new ArrayList<>();
            while (!there.waiting.isEmpty()) {
                int size = there.waiting.peek().data().length + EthernetFrame.OVERHEAD;
                if (!pairs.domain(out).carries(size, level.getGameTime())) {
                    break;
                }
                there.bytesWaiting -= size;
                there.out += there.waiting.peek().data().length;
                now.add(there.waiting.remove());
            }
            if (!now.isEmpty()) {
                pairs.deliver(pairs.domain(out), out, now);
            }
        }
    }

    /** A hub that is still to be looked at, and the cable or line by which it was found. */
    private record Step(BlockPos hub, Object from) { }

    private Domain follow(Node card) {
        Domain domain = new Domain();
        domain.add(card, isSwitch(card));
        ArrayDeque<Step> todo = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        Node first = cables.get(card);
        if (first != null) {
            if (isSwitch(first)) {
                domain.switches.add(first);
            } else if (isHub(first)) {
                todo.add(new Step(first.pos(), cable(card, first)));
            } else {
                domain.cards.add(first);
            }
        } else {
            line(card, null, domain, todo);
        }
        while (!todo.isEmpty()) {
            Step step = todo.remove();
            domain.hubs.add(step.hub);
            if (!hub(step.hub).works) {
                continue;
            }
            if (!seen.add(step.hub)) {
                domain.state = State.HUB_LOOP;
                continue;
            }
            for (int port = 0; port < Kind.HUB.sockets; port++) {
                Node here = new Node(step.hub, port), there = cables.get(here);
                if (there == null || cable(here, there).equals(step.from)) {
                    continue;
                }
                if (isSwitch(there)) {
                    domain.switches.add(there);
                } else if (isHub(there)) {
                    todo.add(new Step(there.pos(), cable(here, there)));
                } else {
                    domain.cards.add(there);
                }
            }
            Node bnc = new Node(step.hub, Kind.HUB.sockets);
            // A hub keeps a line without terminators away from the others.
            if (Coax.of(level).state(bnc) == State.GOOD && Coax.of(level).line(bnc) != step.from) {
                line(bnc, step.hub, domain, todo);
            }
        }
        if (domain.state == State.GOOD && seen.size() > MOST_HUBS) {
            domain.state = State.TOO_MANY_HUBS;
        }
        return domain;
    }

    /** Adds everything on a line of coaxial cable. */
    private void line(Node from, BlockPos hub, Domain domain, ArrayDeque<Step> todo) {
        Coax.Line line = Coax.of(level).line(from);
        for (Node node : line.nodes()) {
            if (isSwitch(node)) {
                if (line.state() == State.GOOD) {
                    domain.switches.add(node);
                }
            } else if (isHub(node)) {
                if (!node.pos().equals(hub)) {
                    todo.add(new Step(node.pos(), line));
                }
            } else if (!cables.containsKey(node)) {
                domain.cards.add(node);
            }
        }
    }

    /** The same for both directions. */
    private static Set<Node> cable(Node a, Node b) { return Set.of(a, b); }

    // ---- Saving ----

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        List<Cable> list = new ArrayList<>();
        Set<Node> done = new HashSet<>();
        cables.forEach((a, b) -> {
            if (done.add(a) & done.add(b)) {
                list.add(new Cable(a, b));
            }
        });
        Cable.CODEC.listOf().encodeStart(NbtOps.INSTANCE, list).ifSuccess(t -> tag.put("cables", t));
        for (boolean works : new boolean[] {false, true}) {
            tag.putLongArray(works ? "hubs_on" : "hubs_off",
                    hubs.entrySet().stream().filter(e -> e.getValue().works == works).mapToLong(e -> e.getKey().asLong()).toArray());
        }
        tag.putLongArray("switches", hubs.entrySet().stream().filter(e -> e.getValue().kind == Kind.SWITCH).mapToLong(e -> e.getKey().asLong()).toArray());
        return tag;
    }

    private static TwistedPairs load(CompoundTag tag, HolderLookup.Provider registries) {
        TwistedPairs pairs = new TwistedPairs();
        Cable.CODEC.listOf().parse(NbtOps.INSTANCE, tag.getList("cables", Tag.TAG_COMPOUND)).resultOrPartial(
                tactcraft.mod.TactCraft.LOG::error).ifPresent(list -> list.forEach(cable -> {
                    pairs.cables.put(cable.a, cable.b);
                    pairs.cables.put(cable.b, cable.a);
                }));
        for (boolean works : new boolean[] {false, true}) {
            for (long pos : tag.getLongArray(works ? "hubs_on" : "hubs_off")) {
                pairs.hubs.put(BlockPos.of(pos), new Hub(works, Kind.HUB));
            }
        }
        for (long pos : tag.getLongArray("switches")) {
            pairs.hubs.computeIfPresent(BlockPos.of(pos), (p, hub) -> new Hub(hub.works, Kind.SWITCH));
        }
        return pairs;
    }
}
