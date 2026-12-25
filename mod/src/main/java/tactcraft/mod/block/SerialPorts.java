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
    /** Ports are counted by the position of their card, see {@link CaseBack}. */
    public static final int MAX = CaseBack.CARDS;
    private static final int MOST_ADDRESSES = 4;
    private static final int CHECK_INTERVAL = 20;
    private static final int UNKNOWN = -1;

    private final ComputerHost owner;
    private final End[] cables = new End[MAX];
    /** Ports with an adapter, which has the other kind of plug. */
    private final boolean[] adapters = new boolean[MAX];
    /** Lines that our machine drives. */
    private final int[] linesOut = new int[MAX];
    /** Lines that our machine has been told of. */
    private final int[] linesIn = new int[MAX];

    public SerialPorts(ComputerHost owner) {
        this.owner = owner;
    }

    /** COM ports are numbered from the first card on. Returns 0 to 3, or -1 if there is no port that works. */
    private int address(int port) {
        if (!owner.card(port).isSerial()) {
            return -1;
        }
        int before = 0;
        for (int i = 0; i < port; i++) {
            before += owner.card(i).isSerial() ? 1 : 0;
        }
        return before < MOST_ADDRESSES ? before : -1;
    }

    /** The card with this address, or -1. */
    private int port(int address) {
        for (int i = 0; i < MAX; i++) {
            if (address(i) == address) {
                return i;
            }
        }
        return -1;
    }

    /** Whether a plug with nine pins fits, not one with twenty-five. */
    public boolean isSmall(int port) { return owner.card(port) == CaseBack.Card.SERIAL_AT != adapters[port]; }

    public boolean hasAdapter(int port) { return adapters[port]; }

    void setAdapter(int port, boolean value) {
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
        if (adapters[port]) {
            setAdapter(port, false);
            Cables.drop(owner.getLevel(), owner.getBlockPos(), Registry.ADAPTER);
        }
    }

    /** Looks for cables whose other end is gone, and for ports whose card is. */
    public void check() {
        if (owner.getLevel().getGameTime() % CHECK_INTERVAL != 0) {
            return;
        }
        for (int i = 0; i < MAX; i++) {
            End end = cables[i];
            if (address(i) < 0) {
                dropAdapter(i);
            }
            if (end == null) {
                continue;
            }
            if (address(i) < 0) {
                drop(i);
            } else if (owner.getLevel().isLoaded(end.pos())) {
                SerialPeer other = other(i);
                if (other == null || !new End(owner.getBlockPos(), i).equals(other.cable(end.port()))) {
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
                IoPort port = IoPort.values()[address(i)];
                computer.submit(machine -> machine.announceLines(port));
            }
        }
    }

    public void stopped() { Arrays.fill(linesOut, 0); }

    /** Carries what the machine has sent to the other ends, and keeps the lines right when cables come and go. */
    public void exchange(RunningComputer computer) {
        for (RunningComputer.Sent sent : computer.takeSerial()) {
            int port = port(sent.port().ordinal());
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
        IoPort address = IoPort.values()[address(port)];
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
                cable.putByte("to_port", (byte) cables[i].port());
                list.add(cable);
            }
        }
        tag.put("serial", list);
        int bits = 0;
        for (int i = 0; i < MAX; i++) {
            bits |= adapters[i] ? 1 << i : 0;
        }
        tag.putInt("serial_adapters", bits);
    }

    public void load(CompoundTag tag) {
        Arrays.fill(cables, null);
        for (int i = 0; i < MAX; i++) {
            adapters[i] = (tag.getInt("serial_adapters") >> i & 1) != 0;
        }
        for (Tag entry : tag.getList("serial", Tag.TAG_COMPOUND)) {
            CompoundTag cable = (CompoundTag) entry;
            int port = cable.getByte("port"), to = cable.getByte("to_port");
            if (port >= 0 && port < MAX && to >= 0 && to < MAX) {
                NbtUtils.readBlockPos(cable, "to").ifPresent(pos -> cables[port] = new End(pos, to));
            }
        }
    }
}
