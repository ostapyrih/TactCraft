package tactcraft.mod.block;

import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import tactcraft.emulator.IoPort;
import tactcraft.emulator.RunningComputer;
import tactcraft.emulator.SerialEvent;
import tactcraft.mod.computer.HardwareCheck;

/**
 * The COM ports at the back of a case and the null modem cables in them. Both computers remember a cable, and it
 * holds only while they agree. What one sends during a tick reaches the other before its next tick.
 */
public final class SerialPorts {
    /** The other end of a cable. */
    public record End(BlockPos pos, int port) { }

    public static final int MAX = 4;
    private static final int CHECK_INTERVAL = 20;
    private static final int UNKNOWN = -1;

    private final PcCaseBlockEntity owner;
    private final End[] cables = new End[MAX];
    /** Lines that our machine drives. */
    private final int[] linesOut = new int[MAX];
    /** Lines that our machine has been told of. */
    private final int[] linesIn = new int[MAX];

    SerialPorts(PcCaseBlockEntity owner) {
        this.owner = owner;
    }

    /** One COM port for each card, in the usual order. */
    private int count() { return HardwareCheck.serialPorts(owner.parts()).size(); }

    public boolean exist() { return count() > 0; }

    /** The first port without a cable, or -1. */
    public int free() {
        for (int i = 0; i < count(); i++) {
            if (cables[i] == null) {
                return i;
            }
        }
        return -1;
    }

    /** The other end of the cable in a port, or null. */
    public End cable(int port) { return cables[port]; }

    private SerialPorts other(int port) {
        End end = cables[port];
        return end != null && owner.getLevel().isLoaded(end.pos)
                && owner.getLevel().getBlockEntity(end.pos) instanceof PcCaseBlockEntity computer ? computer.serial() : null;
    }

    /** Connects two free ports. */
    public static void connect(SerialPorts a, int portA, SerialPorts b, int portB) {
        a.set(portA, new End(b.owner.getBlockPos(), portB));
        b.set(portB, new End(a.owner.getBlockPos(), portA));
    }

    private void set(int port, End end) {
        cables[port] = end;
        owner.cablesChanged();
    }

    /** Pulls out the last cable. Returns false when there is none. */
    boolean disconnectLast() {
        for (int i = MAX - 1; i >= 0; i--) {
            if (cables[i] != null) {
                disconnect(i);
                return true;
            }
        }
        return false;
    }

    private void disconnect(int port) {
        SerialPorts other = other(port);
        if (other != null) {
            other.set(cables[port].port, null);
        }
        set(port, null);
    }

    /** The case is gone. Returns how many cables fall out. */
    int disconnectAll() {
        int count = 0;
        while (disconnectLast()) {
            count++;
        }
        return count;
    }

    /** Looks for cables whose other end is gone, and for ports whose card is. */
    void check() {
        if (owner.getLevel().getGameTime() % CHECK_INTERVAL != 0) {
            return;
        }
        int count = count();
        for (int i = 0; i < MAX; i++) {
            End end = cables[i];
            if (end == null) {
                continue;
            }
            if (i >= count) {
                disconnect(i);
                Cables.drop(owner.getLevel(), owner.getBlockPos(), tactcraft.mod.Registry.SERIAL_CABLE);
            } else if (owner.getLevel().isLoaded(end.pos)) {
                SerialPorts other = other(i);
                if (other == null || !new End(owner.getBlockPos(), i).equals(other.cables[end.port])) {
                    set(i, null);
                }
            }
        }
    }

    // ---- Data ----

    /** Call when a machine starts or wakes. */
    void started(RunningComputer computer) {
        Arrays.fill(linesOut, 0);
        Arrays.fill(linesIn, UNKNOWN);
        for (IoPort port : HardwareCheck.serialPorts(owner.parts())) {
            computer.submit(machine -> machine.announceLines(port));
        }
    }

    void stopped() { Arrays.fill(linesOut, 0); }

    /** Carries what the machine has sent to the other ends, and keeps the lines right when cables come and go. */
    void exchange(RunningComputer computer) {
        for (RunningComputer.Sent sent : computer.takeSerial()) {
            int port = sent.port().ordinal();
            for (SerialEvent event : sent.events()) {
                if (event.kind() == SerialEvent.Kind.LINES) {
                    linesOut[port] = event.value();
                }
            }
            SerialPorts other = other(port);
            if (other != null) {
                other.receive(cables[port].port, sent.events().stream().map(SerialEvent::crossed).toList());
            }
        }
        for (int i = 0; i < count(); i++) {
            SerialPorts other = other(i);
            int lines = other == null ? 0 : SerialEvent.lines(0, other.linesOut[cables[i].port]).crossed().value();
            if (lines != linesIn[i]) {
                receive(i, List.of(SerialEvent.lines(0, lines)));
            }
        }
    }

    private void receive(int port, List<SerialEvent> events) {
        RunningComputer computer = owner.running();
        if (computer == null || port >= count()) {
            return;
        }
        for (SerialEvent event : events) {
            if (event.kind() == SerialEvent.Kind.LINES) {
                linesIn[port] = event.value();
            }
        }
        IoPort address = IoPort.values()[port];
        computer.submit(machine -> machine.receiveSerial(address, events));
    }

    // ---- Saving, also for clients ----

    void save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (int i = 0; i < MAX; i++) {
            if (cables[i] != null) {
                CompoundTag cable = new CompoundTag();
                cable.putByte("port", (byte) i);
                cable.put("to", NbtUtils.writeBlockPos(cables[i].pos));
                cable.putByte("to_port", (byte) cables[i].port);
                list.add(cable);
            }
        }
        tag.put("serial", list);
    }

    void load(CompoundTag tag) {
        Arrays.fill(cables, null);
        for (Tag entry : tag.getList("serial", Tag.TAG_COMPOUND)) {
            CompoundTag cable = (CompoundTag) entry;
            int port = cable.getByte("port"), to = cable.getByte("to_port");
            if (port >= 0 && port < MAX && to >= 0 && to < MAX) {
                NbtUtils.readBlockPos(cable, "to").ifPresent(pos -> cables[port] = new End(pos, to));
            }
        }
    }
}
