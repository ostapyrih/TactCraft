package tactcraft.mod.ethernet;

import java.util.Arrays;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import tactcraft.emulator.EthernetFrame;
import tactcraft.emulator.IoPort;
import tactcraft.emulator.RunningComputer;
import tactcraft.mod.block.CaseBack;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.computer.HardwareCheck;
import tactcraft.mod.ethernet.Coax.Line;
import tactcraft.mod.ethernet.Coax.Node;
import tactcraft.mod.ethernet.Coax.State;
import tactcraft.mod.ethernet.Coax.Tee;

/** The network cards of a computer. {@link Coax} knows the cables; here frames go in and out. */
public final class NetworkPorts {
    private static final int CHECK_INTERVAL = 20;

    private final PcCaseBlockEntity owner;
    /** Whether our machine has been told that its line works. */
    private final boolean[] told = new boolean[CaseBack.CARDS];
    /** What clients see. */
    private final Tee[] tees = new Tee[CaseBack.CARDS];
    private final State[] states = new State[CaseBack.CARDS];

    public NetworkPorts(PcCaseBlockEntity owner) {
        this.owner = owner;
        Arrays.fill(states, State.NO_TEE);
    }

    private Coax coax() { return Coax.of((ServerLevel) owner.getLevel()); }

    public Node node(int port) { return new Node(owner.getBlockPos(), port); }

    /** Addresses go to the cards in the order of their slots. Null for a card too many, or for no card. */
    private IoPort address(int port) {
        if (owner.card(port) != CaseBack.Card.ETHERNET) {
            return null;
        }
        int before = 0;
        for (int i = 0; i < port; i++) {
            before += owner.card(i) == CaseBack.Card.ETHERNET ? 1 : 0;
        }
        return before < HardwareCheck.NETWORK.size() ? HardwareCheck.NETWORK.get(before) : null;
    }

    public boolean isPort(int port) { return port >= 0 && port < CaseBack.CARDS && address(port) != null; }

    public Tee tee(int port) { return owner.getLevel().isClientSide ? tees[port] : coax().tee(node(port)); }

    public State state(int port) { return owner.getLevel().isClientSide ? states[port] : coax().state(node(port)); }

    /** Tells a player how the line at a card is. */
    public void describe(Player player, int port) {
        State state = state(port);
        Component text = Component.translatable("message.tactcraft.network_" + state.name().toLowerCase(java.util.Locale.ROOT));
        if (state == State.NO_TEE) {
            text = Component.translatable("gui.tactcraft.port_network", text);
        } else {
            Line line = coax().line(node(port));
            text = Component.translatable("message.tactcraft.network_line", text, line.nodes().size(), line.length());
        }
        player.displayClientMessage(text, true);
    }

    /** Lets everything fall off a card that is no longer there, and off cases that vanished without a word. */
    public void check() {
        if (owner.getLevel().getGameTime() % CHECK_INTERVAL != 0) {
            return;
        }
        Coax coax = coax();
        for (int i = 0; i < CaseBack.CARDS; i++) {
            if (coax.tee(node(i)) == null) {
                continue;
            }
            if (!isPort(i)) {
                strip(i);
                continue;
            }
            for (Node other : coax.line(node(i)).nodes()) {
                if (owner.getLevel().isLoaded(other.pos()) && !(owner.getLevel().getBlockEntity(other.pos()) instanceof PcCaseBlockEntity)) {
                    while (!coax.pull(other).isEmpty()) { }
                }
            }
        }
    }

    private void strip(int port) {
        for (ItemStack part; !(part = coax().pull(node(port))).isEmpty(); ) {
            Block.popResource(owner.getLevel(), owner.getBlockPos(), part);
        }
    }

    /** The case is gone. */
    public void disconnectAll() {
        for (int i = 0; i < CaseBack.CARDS; i++) {
            strip(i);
        }
    }

    // ---- Frames ----

    /** Call when a machine starts or wakes. */
    public void started(RunningComputer computer) {
        Arrays.fill(told, false);
        int id = owner.computerId().hashCode();
        for (IoPort port : HardwareCheck.networkPorts(owner.parts())) {
            // The first three bytes were Novell's, whose card this is.
            int number = id * 2 + HardwareCheck.NETWORK.indexOf(port);
            byte[] address = {0, 0, 0x1B, (byte) (number >> 16), (byte) (number >> 8), (byte) number};
            computer.submit(machine -> machine.setNetworkAddress(port, address));
        }
    }

    /** Carries what our machine has sent to all others on the line. */
    public void exchange(RunningComputer computer) {
        List<RunningComputer.SentFrames> sent = computer.takeFrames();
        for (int i = 0; i < CaseBack.CARDS; i++) {
            IoPort address = address(i);
            if (address == null) {
                continue;
            }
            boolean works = state(i) == State.GOOD;
            if (works != told[i]) {
                told[i] = works;
                computer.submit(machine -> machine.setNetworkCable(address, works));
            }
            if (works) {
                for (RunningComputer.SentFrames frames : sent) {
                    if (frames.port() == address) {
                        send(node(i), frames.frames());
                    }
                }
            }
        }
    }

    private void send(Node from, List<EthernetFrame> frames) {
        Line line = coax().line(from);
        int bytes = frames.stream().mapToInt(frame -> frame.data().length + EthernetFrame.OVERHEAD).sum();
        if (!line.carries(bytes, owner.getLevel().getGameTime())) {
            return;
        }
        for (Node node : line.nodes()) {
            if (!node.equals(from) && owner.getLevel().isLoaded(node.pos())
                    && owner.getLevel().getBlockEntity(node.pos()) instanceof PcCaseBlockEntity other) {
                other.network().receive(node.port(), frames);
            }
        }
    }

    private void receive(int port, List<EthernetFrame> frames) {
        RunningComputer computer = owner.running();
        IoPort address = address(port);
        if (computer != null && address != null) {
            computer.submit(machine -> machine.receiveFrames(address, frames));
        }
    }

    // ---- For clients ----

    public void save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (int i = 0; i < CaseBack.CARDS; i++) {
            Tee tee = isPort(i) ? tee(i) : null;
            if (tee != null) {
                CompoundTag entry = new CompoundTag();
                entry.putByte("port", (byte) i);
                entry.putByte("state", (byte) state(i).ordinal());
                Tee.CODEC.encodeStart(NbtOps.INSTANCE, tee).ifSuccess(t -> entry.put("tee", t));
                list.add(entry);
            }
        }
        tag.put("network", list);
    }

    public void load(CompoundTag tag) {
        Arrays.fill(tees, null);
        Arrays.fill(states, State.NO_TEE);
        for (Tag t : tag.getList("network", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) t;
            int port = entry.getByte("port");
            Tee.CODEC.parse(NbtOps.INSTANCE, entry.get("tee")).ifSuccess(tee -> tees[port] = tee);
            states[port] = State.values()[entry.getByte("state")];
        }
    }

    /** Whether a cable leads far away, for drawing. */
    public boolean hasCables() { return Arrays.stream(tees).anyMatch(tee -> tee != null); }
}
