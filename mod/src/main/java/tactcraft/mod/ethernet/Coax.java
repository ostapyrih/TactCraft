package tactcraft.mod.ethernet;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import tactcraft.mod.Registry;
import tactcraft.mod.block.PcCaseBlockEntity;

/**
 * The thin Ethernet cabling (10BASE2) of one dimension. Each network card carries a T-piece, cables run from one to
 * the next, and both ends of the whole line need a terminator; otherwise echoes ruin everything on it. All of it is
 * known here, so that a line also works across chunks that are not loaded.
 */
public final class Coax extends SavedData {
    /** Rules of 10BASE2, a metre being a block. */
    public static final int LONGEST_LINE = 185, MOST_STATIONS = 30;
    public static final int LONGEST_CABLE = 32;
    public static final int SIDES = 2;

    /** How a line is. */
    public enum State { NO_TEE, GOOD, OPEN, LOOP, TOO_LONG, TOO_MANY }

    /** A network card: its case and the position of its bracket. */
    public record Node(BlockPos pos, int port) {
        static final Codec<Node> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Node::pos), Codec.INT.fieldOf("port").forGetter(Node::port)).apply(i, Node::new));

        public Node {
            pos = pos.immutable();
        }
    }

    /** One side of the T-piece at a card. */
    public record End(Node node, int side) {
        static final Codec<End> CODEC = RecordCodecBuilder.create(i -> i.group(
                Node.CODEC.fieldOf("node").forGetter(End::node),
                Codec.intRange(0, SIDES - 1).fieldOf("side").forGetter(End::side)).apply(i, End::new));
    }

    /** What is on one side of a T-piece: nothing, a terminator, or a cable to somewhere. */
    public record Side(boolean terminated, Optional<End> cable) {
        static final Side FREE = new Side(false, Optional.empty()), TERMINATOR = new Side(true, Optional.empty());
        static final Codec<Side> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.BOOL.optionalFieldOf("terminated", false).forGetter(Side::terminated),
                End.CODEC.optionalFieldOf("cable").forGetter(Side::cable)).apply(i, Side::new));

        static Side to(End end) { return new Side(false, Optional.of(end)); }

        public boolean isFree() { return !terminated && cable.isEmpty(); }
    }

    public record Tee(Side first, Side second) {
        static final Tee BARE = new Tee(Side.FREE, Side.FREE);
        public static final Codec<Tee> CODEC = RecordCodecBuilder.create(i -> i.group(
                Side.CODEC.fieldOf("first").forGetter(Tee::first), Side.CODEC.fieldOf("second").forGetter(Tee::second)).apply(i, Tee::new));

        public Side side(int side) { return side == 0 ? first : second; }

        Tee with(int side, Side value) { return side == 0 ? new Tee(value, second) : new Tee(first, value); }
    }

    /** Everything that is joined by cables. */
    public static final class Line {
        private final List<Node> nodes;
        private final int length;
        private final State state;
        private long tick;
        private int bytes;

        private Line(List<Node> nodes, int length, State state) {
            this.nodes = nodes;
            this.length = length;
            this.state = state;
        }

        public List<Node> nodes() { return nodes; }

        public int length() { return length; }

        public State state() { return state; }

        /** Whether the line still has time for this much in the tick. All stations share its ten megabits. */
        boolean carries(int size, long now) {
            if (tick != now) {
                tick = now;
                bytes = 0;
            }
            bytes += size;
            return bytes <= 10_000_000 / 8 / 20;
        }
    }

    private record Entry(Node node, Tee tee) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Node.CODEC.fieldOf("node").forGetter(Entry::node), Tee.CODEC.fieldOf("tee").forGetter(Entry::tee)).apply(i, Entry::new));
    }

    private static final Factory<Coax> FACTORY = new Factory<>(Coax::new, Coax::load);

    private final Map<Node, Tee> tees = new HashMap<>();
    private final Map<Node, Line> lines = new HashMap<>();
    private ServerLevel level;

    public static Coax of(ServerLevel level) {
        Coax coax = level.getDataStorage().computeIfAbsent(FACTORY, "tactcraft_coax");
        coax.level = level;
        return coax;
    }

    /** The T-piece on a card, or null. */
    public Tee tee(Node node) { return tees.get(node); }

    /** A side of the T-piece without anything on it, or -1. */
    public int freeSide(Node node) {
        Tee tee = tees.get(node);
        return tee == null ? -1 : tee.first.isFree() ? 0 : tee.second.isFree() ? 1 : -1;
    }

    // ---- What players do ----

    public void addTee(Node node) {
        tees.put(node, Tee.BARE);
        changed(Set.of(node));
    }

    public void terminate(Node node, int side) {
        tees.computeIfPresent(node, (n, tee) -> tee.with(side, Side.TERMINATOR));
        changed(Set.of(node));
    }

    public void connect(End a, End b) {
        tees.computeIfPresent(a.node, (n, tee) -> tee.with(a.side, Side.to(b)));
        tees.computeIfPresent(b.node, (n, tee) -> tee.with(b.side, Side.to(a)));
        changed(Set.of(a.node));
    }

    /** Takes one thing off a card, the T-piece last. Returns it, or nothing when the card is bare. */
    public ItemStack pull(Node node) {
        Tee tee = tees.get(node);
        if (tee == null) {
            return ItemStack.EMPTY;
        }
        Set<Node> touched = new LinkedHashSet<>(line(node).nodes);
        for (int side = SIDES - 1; side >= 0; side--) {
            Side there = tee.side(side);
            if (there.isFree()) {
                continue;
            }
            there.cable.ifPresent(end -> tees.computeIfPresent(end.node, (n, other) -> other.with(end.side, Side.FREE)));
            tees.put(node, tee.with(side, Side.FREE));
            changed(touched);
            return there.terminated ? Registry.BNC_TERMINATOR.toStack() : Registry.NETWORK_COAX_CABLE.toStack();
        }
        tees.remove(node);
        changed(touched);
        return Registry.BNC_TEE.toStack();
    }

    private void changed(Set<Node> nodes) {
        lines.clear();
        setDirty();
        Set<Node> all = new LinkedHashSet<>(nodes);
        nodes.stream().filter(tees::containsKey).forEach(node -> all.addAll(line(node).nodes));
        all.stream().map(Node::pos).distinct().forEach(pos -> {
            if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof PcCaseBlockEntity computer) {
                computer.cablesChanged();
            }
        });
    }

    // ---- Lines ----

    /** The line that a card with a T-piece is on. */
    public Line line(Node node) {
        Line line = lines.get(node);
        if (line == null) {
            line = follow(node);
            for (Node member : line.nodes) {
                lines.put(member, line);
            }
        }
        return line;
    }

    /** Goes to one end first and then along the whole line. */
    private Line follow(Node from) {
        End at = new End(from, 0);
        for (Optional<End> next; (next = tees.get(at.node).side(at.side).cable).isPresent(); ) {
            at = new End(next.get().node, 1 - next.get().side);
            if (at.node.equals(from)) {
                break;
            }
        }
        List<Node> nodes = new ArrayList<>();
        Node start = at.node;
        boolean ends = tees.get(start).side(at.side).terminated, loop = false;
        int length = 0;
        at = new End(start, 1 - at.side);
        nodes.add(start);
        for (Optional<End> next; (next = tees.get(at.node).side(at.side).cable).isPresent(); ) {
            length += Math.max(1, (int) Math.ceil(Math.sqrt(at.node.pos.distSqr(next.get().node.pos))));
            at = new End(next.get().node, 1 - next.get().side);
            if (at.node.equals(start)) {
                loop = true;
                break;
            }
            nodes.add(at.node);
        }
        ends &= tees.get(at.node).side(at.side).terminated;
        return new Line(List.copyOf(nodes), length, loop ? State.LOOP : !ends ? State.OPEN : length > LONGEST_LINE ? State.TOO_LONG
                : nodes.size() > MOST_STATIONS ? State.TOO_MANY : State.GOOD);
    }

    public State state(Node node) { return tees.containsKey(node) ? line(node).state : State.NO_TEE; }

    // ---- Saving ----

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        List<Entry> entries = tees.entrySet().stream().map(e -> new Entry(e.getKey(), e.getValue())).toList();
        Entry.CODEC.listOf().encodeStart(NbtOps.INSTANCE, entries).ifSuccess(list -> tag.put("tees", list));
        return tag;
    }

    private static Coax load(CompoundTag tag, HolderLookup.Provider registries) {
        Coax coax = new Coax();
        Entry.CODEC.listOf().parse(NbtOps.INSTANCE, tag.getList("tees", net.minecraft.nbt.Tag.TAG_COMPOUND)).resultOrPartial(
                tactcraft.mod.TactCraft.LOG::error).ifPresent(list -> list.forEach(entry -> coax.tees.put(entry.node, entry.tee)));
        // A cable holds only while both ends agree.
        coax.tees.replaceAll((node, tee) -> {
            for (int i = 0; i < SIDES; i++) {
                End here = new End(node, i);
                if (tee.side(i).cable.filter(end -> !coax.tees.getOrDefault(end.node, Tee.BARE).side(end.side).cable.equals(Optional.of(here))).isPresent()) {
                    tee = tee.with(i, Side.FREE);
                }
            }
            return tee;
        });
        return coax;
    }
}
