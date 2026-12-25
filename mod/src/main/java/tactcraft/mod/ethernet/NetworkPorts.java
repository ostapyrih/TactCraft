package tactcraft.mod.ethernet;

import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import tactcraft.emulator.EthernetFrame;
import tactcraft.emulator.IoPort;
import tactcraft.emulator.RunningComputer;
import tactcraft.mod.Registry;
import tactcraft.mod.block.AntennaBlock;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.CaseBack;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.computer.HardwareCheck;
import tactcraft.mod.radio.Airwaves;
import tactcraft.mod.radio.Airwaves.RadioCard;
import tactcraft.mod.ethernet.Coax.Line;
import tactcraft.mod.ethernet.Coax.Node;
import tactcraft.mod.ethernet.Coax.State;
import tactcraft.mod.ethernet.Coax.Tee;
import tactcraft.mod.radio.Mount;

/** The network cards of a computer. {@link Coax} and {@link TwistedPairs} know the cables; here frames go in and out. */
public final class NetworkPorts implements NetworkDevice {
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

    private final RadioCard[] radios = new RadioCard[CaseBack.CARDS];
    /** Those at the wireless cards, or null. */
    private final BlockPos[] antennas = new BlockPos[CaseBack.CARDS];

    private TwistedPairs pairs() { return TwistedPairs.of((ServerLevel) owner.getLevel()); }

    private Coax coax() { return Coax.of((ServerLevel) owner.getLevel()); }

    @Override
    public Node node(int port) { return new Node(owner.getBlockPos(), port); }

    /** Addresses go to the cards in the order of their slots. Null for a card too many, or for no card. */
    private IoPort address(int port) { return HardwareCheck.networkPort(owner::card, port); }

    /** Whether there is a network card that works. */
    public boolean isPort(int port) { return port >= 0 && port < CaseBack.CARDS && address(port) != null; }

    @Override
    public boolean hasBnc(int port) { return isPort(port) && owner.card(port) != CaseBack.Card.WAVELAN; }

    public boolean hasAntennaSocket(int port) { return isPort(port) && owner.card(port) == CaseBack.Card.WAVELAN; }

    @Override
    public boolean hasRj45(int port) { return isPort(port) && owner.card(port) == CaseBack.Card.NE2000; }

    @Override
    public void cablesChanged() { owner.cablesChanged(); }

    public Tee tee(int port) { return owner.getLevel().isClientSide ? tees[port] : coax().tee(node(port)); }

    public State state(int port) {
        return owner.getLevel().isClientSide ? states[port] : owner.card(port) == CaseBack.Card.WAVELAN ? State.RADIO : pairs().state(node(port));
    }

    @Override
    public void describe(Player player, int port) {
        State state = state(port);
        Component text = Component.translatable("message.tactcraft.network_" + state.name().toLowerCase(java.util.Locale.ROOT));
        if (state == State.NO_TEE) {
            text = Component.translatable("gui.tactcraft.port_network", text);
        } else if (state == State.RADIO) {
            RadioCard radio = radios[port];
            text = radio == null ? Component.translatable("message.tactcraft.network_radio_off")
                    : Component.translatable(antennas[port] == null ? "message.tactcraft.network_radio_on" : "message.tactcraft.network_radio_antenna", radio.heardStations());
        } else if (pairs().other(node(port)) != null) {
            text = state == State.GOOD ? Component.translatable("message.tactcraft.network_hub", pairs().domain(node(port)).cards().size()) : text;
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
        for (int i = 0; i < CaseBack.CARDS; i++) {
            Node pair = pairs().other(node(i));
            BlockPos antenna = antennas[i];
            if (antenna != null && (!hasAntennaSocket(i)
                    || owner.getLevel().isLoaded(antenna) && !(owner.getLevel().getBlockState(antenna).getBlock() instanceof AntennaBlock))) {
                dropAntenna(i);
            }
            boolean tee = coax().tee(node(i)) != null;
            if (pair != null && !hasRj45(i) || tee && !hasBnc(i)) {
                strip(i);
                continue;
            }
            if (pair != null && isGone(pair)) {
                pairs().pull(pair);
            }
            if (tee) {
                for (Node other : coax().line(node(i)).nodes()) {
                    if (isGone(other)) {
                        while (!coax().pull(other).isEmpty()) { }
                    }
                }
            }
        }
    }

    private boolean isGone(Node node) { return owner.getLevel().isLoaded(node.pos()) && NetworkDevice.at(owner.getLevel(), node.pos()) == null; }

    private void strip(int port) {
        for (ItemStack part; !(part = NetworkCabling.pull((ServerLevel) owner.getLevel(), node(port))).isEmpty(); ) {
            Block.popResource(owner.getLevel(), owner.getBlockPos(), part);
        }
    }

    /** The case is gone. */
    public void disconnectAll() {
        for (int i = 0; i < CaseBack.CARDS; i++) {
            strip(i);
            dropAntenna(i);
        }
    }

    // ---- Antennas of wireless cards ----

    /** Position of the antenna at a card, or null. */
    public BlockPos antenna(int port) { return antennas[port]; }

    public boolean usesAntenna(BlockPos antenna) { return Arrays.asList(antennas).contains(antenna); }

    /** The first wireless card without a cable, or -1. */
    public int freeAntennaSocket() {
        for (int i = 0; i < CaseBack.CARDS; i++) {
            if (hasAntennaSocket(i) && antennas[i] == null) {
                return i;
            }
        }
        return -1;
    }

    /** @param pos an antenna that is free, or null */
    public void connectAntenna(int port, BlockPos pos) {
        antennas[port] = pos == null ? null : pos.immutable();
        closeRadio(port);  // opens again with the new antenna on the next tick
        cablesChanged();
    }

    private void dropAntenna(int port) {
        if (antennas[port] != null) {
            connectAntenna(port, null);
            Cables.drop(owner.getLevel(), owner.getBlockPos(), Registry.COAX_CABLE);
        }
    }

    private void closeRadio(int port) {
        if (radios[port] != null) {
            radios[port].close();
            radios[port] = null;
        }
    }

    public void saveAntennas(CompoundTag tag) {
        for (int i = 0; i < CaseBack.CARDS; i++) {
            if (antennas[i] != null) {
                tag.put("antenna" + i, NbtUtils.writeBlockPos(antennas[i]));
            }
        }
    }

    public void loadAntennas(CompoundTag tag) {
        for (int i = 0; i < CaseBack.CARDS; i++) {
            antennas[i] = NbtUtils.readBlockPos(tag, "antenna" + i).orElse(null);
        }
    }

    // ---- Frames ----

    /** Call when a machine starts or wakes. */
    public void started(RunningComputer computer) {
        Arrays.fill(told, false);
        int id = owner.computerId().hashCode();
        List<IoPort> ports = HardwareCheck.networkPorts(owner.parts());
        for (IoPort port : ports) {
            // The first three bytes were Novell's, whose card this is.
            int number = id * 2 + ports.indexOf(port);
            byte[] address = {0, 0, 0x1B, (byte) (number >> 16), (byte) (number >> 8), (byte) number};
            computer.submit(machine -> machine.setNetworkAddress(port, address));
        }
    }

    /** The machine is off. */
    public void stopped() {
        for (int i = 0; i < CaseBack.CARDS; i++) {
            closeRadio(i);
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
            State state = state(i);
            boolean works = state == State.GOOD || state == State.RADIO;
            if (works != told[i]) {
                told[i] = works;
                computer.submit(machine -> machine.setNetworkCable(address, works));
                cablesChanged();  // so that clients know, too
            }
            if (state == State.RADIO) {
                if (radios[i] == null && antennas[i] != null && !owner.getLevel().isLoaded(antennas[i])) {
                    continue;
                }
                if (radios[i] == null) {
                    radios[i] = Airwaves.of((ServerLevel) owner.getLevel()).openCard(Airwaves.point(owner.getBlockPos()),
                            antennas[i] == null ? null : Mount.of(owner.getLevel(), antennas[i], owner.getBlockPos()));
                }
                List<EthernetFrame> heard = radios[i].takeHeard();
                if (!heard.isEmpty()) {
                    receive(i, heard);
                }
            }
            if (works) {
                for (RunningComputer.SentFrames frames : sent) {
                    if (frames.port() == address) {
                        if (radios[i] != null) {
                            radios[i].send(frames.frames());
                        } else {
                            send(node(i), frames.frames());
                        }
                    }
                }
            }
        }
    }

    private void send(Node from, List<EthernetFrame> frames) {
        TwistedPairs.Domain network = pairs().domain(from);
        int bytes = frames.stream().mapToInt(frame -> frame.data().length + EthernetFrame.OVERHEAD).sum();
        if (!network.carries(bytes, owner.getLevel().getGameTime())) {
            return;
        }
        for (Node node : network.cards()) {
            if (!node.equals(from) && owner.getLevel().isLoaded(node.pos())
                    && NetworkDevice.at(owner.getLevel(), node.pos()) instanceof NetworkDevice other) {
                other.receive(node.port(), frames);
            }
        }
    }

    @Override
    public void receive(int port, List<EthernetFrame> frames) {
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
            if (tee != null || state(i) != State.NO_TEE) {
                CompoundTag entry = new CompoundTag();
                entry.putByte("port", (byte) i);
                entry.putByte("state", (byte) state(i).ordinal());
                if (tee != null) {
                    Tee.CODEC.encodeStart(NbtOps.INSTANCE, tee).ifSuccess(t -> entry.put("tee", t));
                }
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
            if (entry.contains("tee")) {
                Tee.CODEC.parse(NbtOps.INSTANCE, entry.get("tee")).ifSuccess(tee -> tees[port] = tee);
            }
            states[port] = State.values()[entry.getByte("state")];
        }
    }

    /** Whether a cable leads far away, for drawing. */
    public boolean hasCables() { return Arrays.stream(tees).anyMatch(tee -> tee != null) || Arrays.stream(antennas).anyMatch(antenna -> antenna != null); }
}
