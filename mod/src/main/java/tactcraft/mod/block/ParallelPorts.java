package tactcraft.mod.block;

import java.util.Arrays;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.Level;
import tactcraft.emulator.IoPort;
import tactcraft.emulator.ParallelDevice;
import tactcraft.emulator.RunningComputer;
import tactcraft.mod.Registry;
import tactcraft.mod.computer.HardwareCheck;
import tactcraft.mod.printer.PrinterBlockEntity;

/** The printer ports at the back of a case and the cables in them. Both ends remember a cable. */
public final class ParallelPorts {
    private static final int CHECK_INTERVAL = 20;

    private final PcCaseBlockEntity owner;
    /** Positions of the printers, by the position of the card, see {@link CaseBack}. */
    private final BlockPos[] cables = new BlockPos[CaseBack.CARDS];
    /** What the running machine has at each port. */
    private final ParallelDevice[] connected = new ParallelDevice[HardwareCheck.PARALLEL.size()];

    ParallelPorts(PcCaseBlockEntity owner) {
        this.owner = owner;
    }

    /** 1 for LPT1, or 0 if there is no port that works. */
    public int number(int position) {
        if (owner.card(position) != CaseBack.Card.PARALLEL) {
            return 0;
        }
        int number = 1;
        for (int i = 0; i < position; i++) {
            number += owner.card(i) == CaseBack.Card.PARALLEL ? 1 : 0;
        }
        return number <= HardwareCheck.PARALLEL.size() ? number : 0;
    }

    public BlockPos cable(int position) { return cables[position]; }

    boolean hasPorts() { return Arrays.asList(ports()).contains(1); }

    private Integer[] ports() {
        Integer[] numbers = new Integer[CaseBack.CARDS];
        Arrays.setAll(numbers, this::number);
        return numbers;
    }

    int free() {
        for (int i = 0; i < CaseBack.CARDS; i++) {
            if (number(i) > 0 && cables[i] == null) {
                return i;
            }
        }
        return -1;
    }

    private static PrinterBlockEntity printer(Level level, BlockPos pos) {
        return pos != null && level.isLoaded(pos) && level.getBlockEntity(pos) instanceof PrinterBlockEntity printer ? printer : null;
    }

    private PrinterBlockEntity printer(int position) {
        PrinterBlockEntity printer = printer(owner.getLevel(), cables[position]);
        return printer != null && printer.isAt(owner.getBlockPos(), owner.firstPort() + position) ? printer : null;
    }

    /** Whether this end of a cable is there. */
    public boolean has(BlockPos printer, int position) {
        return position >= 0 && position < CaseBack.CARDS && printer.equals(cables[position]);
    }

    public void connect(PrinterBlockEntity printer, int position) {
        cables[position] = printer.getBlockPos();
        printer.setComputer(owner.getBlockPos(), owner.firstPort() + position);
        owner.cablesChanged();
    }

    public void disconnect(int position) {
        PrinterBlockEntity printer = printer(position);
        cables[position] = null;
        if (printer != null) {
            printer.setComputer(null, 0);
        }
        owner.cablesChanged();
    }

    /** The case is gone. Returns how many cables fall out. */
    int disconnectAll() {
        int count = 0;
        for (int i = 0; i < CaseBack.CARDS; i++) {
            if (cables[i] != null) {
                disconnect(i);
                count++;
            }
        }
        return count;
    }

    /** Looks for cables whose printer is gone, and for ports whose card is. */
    void check() {
        if (owner.getLevel().getGameTime() % CHECK_INTERVAL != 0) {
            return;
        }
        for (int i = 0; i < CaseBack.CARDS; i++) {
            if (cables[i] == null) {
                continue;
            }
            if (number(i) == 0) {
                disconnect(i);
                Cables.drop(owner.getLevel(), owner.getBlockPos(), Registry.PARALLEL_CABLE);
            } else if (owner.getLevel().isLoaded(cables[i]) && printer(i) == null) {
                cables[i] = null;
                owner.cablesChanged();
            }
        }
    }

    /** A new machine knows nothing about what is plugged in. */
    void started() { Arrays.fill(connected, null); }

    /** Tells the machine when a printer comes or goes. */
    void exchange(RunningComputer computer) {
        for (int i = 0; i < CaseBack.CARDS; i++) {
            int number = number(i);
            if (number == 0) {
                continue;
            }
            PrinterBlockEntity printer = printer(i);
            ParallelDevice device = printer == null ? ParallelDevice.NOTHING : printer.link();
            if (!Objects.equals(connected[number - 1], device)) {
                connected[number - 1] = device;
                IoPort port = HardwareCheck.PARALLEL.get(number - 1);
                computer.submit(machine -> machine.connect(port, device));
            }
        }
    }

    void save(CompoundTag tag) {
        CompoundTag list = new CompoundTag();
        for (int i = 0; i < CaseBack.CARDS; i++) {
            if (cables[i] != null) {
                list.put(String.valueOf(i), NbtUtils.writeBlockPos(cables[i]));
            }
        }
        tag.put("parallel", list);
    }

    void load(CompoundTag tag) {
        CompoundTag list = tag.getCompound("parallel");
        for (int i = 0; i < CaseBack.CARDS; i++) {
            cables[i] = NbtUtils.readBlockPos(list, String.valueOf(i)).orElse(null);
        }
    }
}
