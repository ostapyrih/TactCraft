package tactcraft.mod.ethernet;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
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
import tactcraft.emulator.EthernetFrame;
import tactcraft.mod.ethernet.Coax.Node;
import tactcraft.mod.ethernet.Coax.State;

/**
 * The twisted pair cabling (10BASE-T) of one dimension and its hubs. A cable has two ends, and one of them goes into a
 * hub, which repeats what it hears to all others, also onto a line of {@link Coax}. Hubs work without their chunk.
 */
public final class TwistedPairs extends SavedData {
    /** Rules of 10BASE-T, a metre being a block. */
    public static final int LONGEST_CABLE = 100, MOST_HUBS = 4;

    /**
     * All cards that hear each other, over cables of any kind. They share ten megabits.
     *
     * @param state GOOD, or what is wrong with the way the hubs are joined
     */
    public static final class Domain {
        private final Set<Node> cards = new HashSet<>();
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
            bytes += size;
            return bytes <= 10_000_000 / 8 / 20;
        }
    }

    private record Cable(Node a, Node b) {
        static final Codec<Cable> CODEC = RecordCodecBuilder.create(i -> i.group(
                Node.CODEC.fieldOf("a").forGetter(Cable::a), Node.CODEC.fieldOf("b").forGetter(Cable::b)).apply(i, Cable::new));
    }

    private static final Factory<TwistedPairs> FACTORY = new Factory<>(TwistedPairs::new, TwistedPairs::load);

    /** Both directions. */
    private final Map<Node, Node> cables = new HashMap<>();
    /** All hubs with a cable, and whether they work. */
    private final Map<BlockPos, Boolean> hubs = new HashMap<>();
    private final Map<Node, Domain> domains = new HashMap<>();
    private ServerLevel level;

    public static TwistedPairs of(ServerLevel level) {
        TwistedPairs pairs = level.getDataStorage().computeIfAbsent(FACTORY, "tactcraft_twisted_pairs");
        pairs.level = level;
        return pairs;
    }

    /** The other end of the cable in this socket, or null. */
    public Node other(Node node) { return cables.get(node); }

    public void setHub(BlockPos pos, boolean works) {
        Boolean before = hubs.put(pos.immutable(), works);
        if (before == null || before != works) {
            changed();
        }
    }

    public void removeHub(BlockPos pos) {
        if (hubs.remove(pos) != null) {
            changed();
        }
    }

    public void connect(Node a, Node b) {
        cables.put(a, b);
        cables.put(b, a);
        changed();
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
        changed();
        tell(node);
        tell(other);
        return true;
    }

    private void tell(Node node) {
        if (level.isLoaded(node.pos()) && NetworkDevice.at(level, node.pos()) instanceof NetworkDevice device) {
            device.cablesChanged();
        }
    }

    private void changed() {
        setDirty();
        forget();
    }

    /** Some cable is different: everything must be followed anew. */
    void forget() { domains.clear(); }

    // ---- Who hears whom ----

    /** How a card is connected. A cable in the RJ-45 socket is used before the BNC socket. */
    public State state(Node card) {
        Node hub = cables.get(card);
        if (hub != null) {
            return hubs.getOrDefault(hub.pos(), false) ? domain(card).state : State.HUB_OFF;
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
        }
        return domain;
    }

    /** Passes frames to all others. Only for a card whose network works. Returns false when there is no time left for them. */
    boolean send(Node from, List<EthernetFrame> frames) {
        Domain network = domain(from);
        int bytes = frames.stream().mapToInt(frame -> frame.data().length + EthernetFrame.OVERHEAD).sum();
        if (!network.carries(bytes, level.getGameTime())) {
            return false;
        }
        for (Node node : network.cards()) {
            if (!node.equals(from) && level.isLoaded(node.pos()) && NetworkDevice.at(level, node.pos()) instanceof NetworkDevice other) {
                other.receive(node.port(), frames);
            }
        }
        return true;
    }

    /** A hub that is still to be looked at, and the cable or line by which it was found. */
    private record Step(BlockPos hub, Object from) { }

    private Domain follow(Node card) {
        Domain domain = new Domain();
        domain.cards.add(card);
        ArrayDeque<Step> todo = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        Node first = cables.get(card);
        if (first != null) {
            todo.add(new Step(first.pos(), cable(card, first)));
        } else {
            line(card, null, domain, todo);
        }
        while (!todo.isEmpty()) {
            Step step = todo.remove();
            if (!hubs.getOrDefault(step.hub, false)) {
                continue;
            }
            if (!seen.add(step.hub)) {
                domain.state = State.HUB_LOOP;
                continue;
            }
            for (int port = 0; port < HubBlockEntity.SOCKETS; port++) {
                Node here = new Node(step.hub, port), there = cables.get(here);
                if (there == null || cable(here, there).equals(step.from)) {
                    continue;
                }
                if (hubs.containsKey(there.pos())) {
                    todo.add(new Step(there.pos(), cable(here, there)));
                } else {
                    domain.cards.add(there);
                }
            }
            Node bnc = new Node(step.hub, HubBlockEntity.BNC);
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
            if (hubs.containsKey(node.pos())) {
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
                    hubs.entrySet().stream().filter(e -> e.getValue() == works).mapToLong(e -> e.getKey().asLong()).toArray());
        }
        return tag;
    }

    private static TwistedPairs load(CompoundTag tag, HolderLookup.Provider registries) {
        TwistedPairs pairs = new TwistedPairs();
        Cable.CODEC.listOf().parse(NbtOps.INSTANCE, tag.getList("cables", Tag.TAG_COMPOUND)).resultOrPartial(
                tactcraft.mod.TactCraft.LOG::error).ifPresent(list -> list.forEach(cable -> {
                    pairs.cables.put(cable.a, cable.b);
                    pairs.cables.put(cable.b, cable.a);
                }));
        for (long pos : tag.getLongArray("hubs_off")) {
            pairs.hubs.put(BlockPos.of(pos), false);
        }
        for (long pos : tag.getLongArray("hubs_on")) {
            pairs.hubs.put(BlockPos.of(pos), true);
        }
        return pairs;
    }
}
