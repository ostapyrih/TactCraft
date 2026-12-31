package tactcraft.mod.block;

import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import tactcraft.emulator.IoPort;
import tactcraft.emulator.RunningComputer;
import tactcraft.emulator.SerialEvent;
import tactcraft.mod.Registry;

/**
 * The COM ports of a computer and the cables in them. Both ends remember a cable, and it holds only while
 * they agree. What one sends during a tick reaches the other before its next tick.
 */
public final class SerialPorts implements SerialPeer {
    /** Ports are counted by their place at the back, see {@link CaseBack#place}. */
    public static final int MAX = CaseBack.PLACES;
    /** COM1 to COM4 are on cards with one port, the others on two cards with four. */
    private static final int SINGLE = 4, MOST_ADDRESSES = IoPort.SERIAL.size();
    private static final int CHECK_INTERVAL = 20;
    private static final int UNKNOWN = -1;

    private final ComputerHost owner;
    private final End[] cables = new End[MAX];
    /** What makes a port fit another kind of plug, or null. */
    private final Adapter[] adapters = new Adapter[MAX];
    /** Lines that our machine drives. */
    private final int[] linesOut = new int[MAX];
    /** Lines that our machine has been told of. */
    private final int[] linesIn = new int[MAX];

    public enum Adapter {
        /** Turns DB-25 into DE-9 and back. */
        SIZE,
        /** A short cable from RJ-45 to DB-25. */
        RJ45;

        public DeferredItem<Item> item() { return this == SIZE ? Registry.ADAPTER : Registry.SERIAL_RJ45_CABLE; }
    }

    public SerialPorts(ComputerHost owner) {
        this.owner = owner;
    }

    /** COM ports are numbered from the first card on. Returns 0 to 11, or -1 if there is no port that works. */
    private int address(int port) {
        int card = CaseBack.cardOf(port), socket = CaseBack.socketOf(port);
        if (card >= CaseBack.CARDS || !owner.card(card).isSerial() || socket > 0 && !hasSeveral(card)) {
            return -1;
        }
        int before = 0;
        for (int i = 0; i < card; i++) {
            before += owner.card(i).isSerial() && hasSeveral(i) == hasSeveral(card) ? 1 : 0;
        }
        if (hasSeveral(card)) {
            int address = SINGLE + before * CaseBack.SOCKETS + socket;
            return address < MOST_ADDRESSES ? address : -1;
        }
        return before < SINGLE ? before : -1;
    }

    /** Whether the card at this port has several, with sockets for RJ-45. */
    public boolean hasSeveral(int port) { return owner.card(port) == CaseBack.Card.MULTI_SERIAL; }

    /** The port with this address, or -1. */
    private int port(int address) {
        for (int i = 0; i < MAX; i++) {
            if (address(i) == address) {
                return i;
            }
        }
        return -1;
    }

    /** Whether a plug with nine pins fits, not one with twenty-five. */
    public boolean isSmall(int port) { return !hasSeveral(port) && owner.card(port) == CaseBack.Card.SERIAL_AT != (adapters[port] == Adapter.SIZE); }

    public boolean hasAdapter(int port) { return adapters[port] != null; }

    Adapter adapter(int port) { return adapters[port]; }

    /** The kind of adapter that this port can take. */
    Adapter adapterFor(int port) { return hasSeveral(port) ? Adapter.RJ45 : Adapter.SIZE; }

    void setAdapter(int port, Adapter value) {
        adapters[port] = value;
        owner.cablesChanged();
    }

    @Override
    public int number(int port) { return address(port) + 1; }

    @Override
    public DeferredItem<Item> cableItem() { return null; }

    /** The item of the cable in a port. */
    DeferredItem<Item> cableItem(int port) {
        SerialPeer other = other(port);
        return other == null || other.cableItem() == null ? Registry.SERIAL_CABLE : other.cableItem();
    }

    @Override
    public BlockPos position() { return owner.getBlockPos(); }

    @Override
    public boolean hasPorts() { return port(0) >= 0; }

    @Override
    public int free() {
        for (int i = 0; i < MAX; i++) {
            if (address(i) >= 0 && cables[i] == null) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public End cable(int port) { return cables[port]; }

    private SerialPeer other(int port) { return SerialPeer.at(owner.getLevel(), cables[port]); }

    @Override
    public void set(int port, End end) {
        cables[port] = end;
        owner.cablesChanged();
    }

    void disconnect(int port) {
        SerialPeer other = other(port);
        if (other != null) {
            other.set(cables[port].port(), null);
        }
        set(port, null);
    }

    /** The case is gone, and the cables fall out. */
    public void dropAll() {
        for (int i = 0; i < MAX; i++) {
            if (cables[i] != null) {
                drop(i);
            }
            dropAdapter(i);
        }
    }

    private void drop(int port) {
        DeferredItem<Item> item = cableItem(port);
        boolean loose = !(other(port) instanceof SerialMouseBlockEntity);
        disconnect(port);
        if (loose) {
            Cables.drop(owner.getLevel(), owner.getBlockPos(), item);
        }
    }

    private void dropAdapter(int port) {
        Adapter adapter = adapters[port];
        if (adapter != null) {
            setAdapter(port, null);
            Cables.drop(owner.getLevel(), owner.getBlockPos(), adapter.item());
        }
    }

    /** Looks for cables whose other end is gone, and for ports whose card is. */
    public void check() {
        if (owner.getLevel().getGameTime() % CHECK_INTERVAL != 0) {
            return;
        }
        for (int i = 0; i < MAX; i++) {
            End end = cables[i];
            if (address(i) < 0 || adapters[i] != null && adapters[i] != adapterFor(i)) {
                dropAdapter(i);
            }
            if (end == null) {
                continue;
            }
            if (address(i) < 0) {
                drop(i);
            } else if (owner.getLevel().isLoaded(end.pos())) {
                SerialPeer other = other(i);
                if (other == null || !new End(owner.getBlockPos(), owner.firstPort() + i).equals(other.cable(end.port()))) {
                    set(i, null);
                }
            }
        }
    }

    // ---- Data ----

    /** Call when a machine starts or wakes. */
    public void started(RunningComputer computer) {
        Arrays.fill(linesOut, 0);
        Arrays.fill(linesIn, UNKNOWN);
        for (int i = 0; i < MAX; i++) {
            if (address(i) >= 0) {
                IoPort port = IoPort.SERIAL.get(address(i));
                computer.submit(machine -> machine.announceLines(port));
            }
        }
    }

    public void stopped() { Arrays.fill(linesOut, 0); }

    /** Carries what the machine has sent to the other ends, and keeps the lines right when cables come and go. */
    public void exchange(RunningComputer computer) {
        for (RunningComputer.Sent sent : computer.takeSerial()) {
            int port = port(IoPort.SERIAL.indexOf(sent.port()));
            if (port < 0) {
                continue;
            }
            for (SerialEvent event : sent.events()) {
                if (event.kind() == SerialEvent.Kind.LINES) {
                    linesOut[port] = event.value();
                }
            }
            SerialPeer other = other(port);
            if (other != null) {
                other.receive(cables[port].port(), sent.events());
            }
        }
        for (int i = 0; i < MAX; i++) {
            if (address(i) < 0) {
                continue;
            }
            SerialPeer other = other(i);
            int lines = other == null ? 0 : other.linesFrom(cables[i].port());
            if (lines != linesIn[i]) {
                deliver(i, List.of(SerialEvent.lines(0, lines)));
            }
        }
    }

    @Override
    public int linesFrom(int port) { return SerialEvent.lines(0, linesOut[port]).crossed().value(); }

    @Override
    public void receive(int port, List<SerialEvent> events) {
        deliver(port, events.stream().map(SerialEvent::crossed).toList());
    }

    private void deliver(int port, List<SerialEvent> events) {
        RunningComputer computer = owner.running();
        if (computer == null || address(port) < 0) {
            return;
        }
        for (SerialEvent event : events) {
            if (event.kind() == SerialEvent.Kind.LINES) {
                linesIn[port] = event.value();
            }
        }
        IoPort address = IoPort.SERIAL.get(address(port));
        computer.submit(machine -> machine.receiveSerial(address, events));
    }

    // ---- Saving, also for clients ----

    public void save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (int i = 0; i < MAX; i++) {
            if (cables[i] != null) {
                CompoundTag cable = new CompoundTag();
                cable.putByte("port", (byte) i);
                cable.put("to", NbtUtils.writeBlockPos(cables[i].pos()));
                cable.putInt("to_port", cables[i].port());
                list.add(cable);
            }
        }
        tag.put("serial", list);
        tag.putLong("serial_adapters", bits(Adapter.SIZE));
        tag.putLong("serial_rj45", bits(Adapter.RJ45));
    }

    private long bits(Adapter kind) {
        long bits = 0;
        for (int i = 0; i < MAX; i++) {
            bits |= adapters[i] == kind ? 1L << i : 0;
        }
        return bits;
    }

    public void load(CompoundTag tag) {
        Arrays.fill(cables, null);
        for (int i = 0; i < MAX; i++) {
            adapters[i] = (tag.getLong("serial_adapters") >> i & 1) != 0 ? Adapter.SIZE : (tag.getLong("serial_rj45") >> i & 1) != 0 ? Adapter.RJ45 : null;
        }
        for (Tag entry : tag.getList("serial", Tag.TAG_COMPOUND)) {
            CompoundTag cable = (CompoundTag) entry;
            int port = cable.getByte("port"), to = cable.getInt("to_port");
            if (port >= 0 && port < MAX && to >= 0 && to < ServerRackBlockEntity.PORTS) {
                NbtUtils.readBlockPos(cable, "to").ifPresent(pos -> cables[port] = new End(pos, to));
            }
        }
    }
}
