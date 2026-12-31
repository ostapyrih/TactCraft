package tactcraft.mod.computer;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import tactcraft.emulator.Disk;
import tactcraft.emulator.FloppyType;
import tactcraft.emulator.IoPort;
import tactcraft.emulator.Machine;
import tactcraft.emulator.RunningComputer;
import tactcraft.emulator.VideoCard;
import tactcraft.mod.Config;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.ComputerHost;
import tactcraft.mod.block.PcCaseBlockEntity;

/**
 * Owns the running computers of the server: worker threads, disk images and the states of sleeping
 * computers. All methods belong to the server thread.
 *
 * <p>A state is written only when a computer goes to sleep (chunk unload, server stop) and is deleted when
 * it wakes. After a server crash there is none, so the computer boots again, as after a power cut. That
 * keeps memory and disk contents consistent.
 */
public final class ComputerManager {
    private static ComputerManager instance;

    private final Path states;
    private final DiskStore disks;
    private final ExecutorService workers;
    private final Set<ComputerHost> active = new HashSet<>();
    /** Computers whose files are still being written or closed. */
    private final Map<UUID, CompletableFuture<Void>> closing = new HashMap<>();

    private ComputerManager(MinecraftServer server) throws IOException {
        Path root = server.getWorldPath(LevelResource.ROOT).resolve(TactCraft.ID);
        states = Files.createDirectories(root.resolve("sleeping"));
        disks = new DiskStore(root.resolve("disks"));
        AtomicInteger number = new AtomicInteger();
        workers = Executors.newFixedThreadPool(Config.WORKER_THREADS.get(), task -> {
            Thread thread = new Thread(task, "TactCraft computer " + number.incrementAndGet());
            thread.setDaemon(true);
            thread.setPriority(Thread.NORM_PRIORITY - 1);
            return thread;
        });
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerAboutToStartEvent event) -> {
            try {
                instance = new ComputerManager(event.getServer());
            } catch (IOException e) {
                throw new UncheckedIOException("cannot create the TactCraft folder in the world", e);
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> {
            if (instance != null) {
                new ArrayList<>(instance.active).forEach(ComputerHost::sleep);
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
            if (instance != null) {
                instance.shutdown();
                instance = null;
            }
        });
    }

    public static ComputerManager get() { return instance; }

    /** The computers that are switched on. */
    public java.util.Collection<ComputerHost> active() { return java.util.Collections.unmodifiableSet(active); }

    public DiskStore disks() { return disks; }

    public boolean isFull() { return active.size() >= Config.MAX_RUNNING.get(); }

    /** Other running computers close enough to breathe the same warm air. */
    public int countActiveNear(PcCaseBlockEntity computer) {
        int count = 0;
        for (ComputerHost other : active) {
            if (other instanceof PcCaseBlockEntity && other != computer && other.getLevel() == computer.getLevel()
                    && other.getBlockPos().closerThan(computer.getBlockPos(), 2.5)) {
                count++;
            }
        }
        return count;
    }

    /** Whether the files of this computer are free, so that it can be started. */
    public boolean isReady(UUID id) {
        CompletableFuture<Void> pending = closing.get(id);
        if (pending != null && pending.isDone()) {
            closing.remove(id);
            return true;
        }
        return pending == null;
    }

    /** Starts a computer, or wakes it if it was asleep. */
    public RunningComputer start(PcCaseBlockEntity owner, CaseInventory parts, byte[] cmos) throws IOException {
        List<FloppyType> drives = new ArrayList<>();
        List<Disk> hardDisks = new ArrayList<>();
        List<Disk> floppies = new ArrayList<>();
        try {
            if (HardwareCheck.hasFloppyController(parts)) {
                for (int i = 0; i < CaseInventory.DRIVES; i++) {
                    FloppyType drive = HardwareCheck.driveType(parts.getStackInSlot(CaseInventory.FIRST_DRIVE + i));
                    if (drive != null) {
                        drives.add(drive);
                        floppies.add(disks.open(parts.readableFloppy(i)));
                    }
                }
            }
            if (HardwareCheck.hasHardDiskController(parts)) {
                for (int slot : new int[] {CaseInventory.HARD_DISK, CaseInventory.HARD_DISK_2}) {
                    Disk disk = disks.open(parts.getStackInSlot(slot));
                    if (disk != null) {
                        hardDisks.add(disk);
                    }
                }
            }
            Machine.Config config = new Machine.Config(parts.type().processor, parts.type().speed(), HardwareCheck.ramKib(parts),
                    HardwareCheck.video(parts), drives, hardDisks,
                    HardwareCheck.ports(parts), cmos, LocalDateTime::now);
            Machine machine = wake(owner.computerId(), config, floppies);
            if (HardwareCheck.hasCardReader(parts)) {
                machine.insertCard(disks.open(parts.getStackInSlot(CaseInventory.MEMORY_CARD)));
            }
            if (HardwareCheck.hasStreamer(parts)) {
                machine.resumeTape(disks.open(parts.getStackInSlot(CaseInventory.TAPE)));
            }
            active.add(owner);
            return new RunningComputer(machine, cmos, workers);
        } catch (IOException | RuntimeException e) {
            closeAll(hardDisks);
            closeAll(floppies);
            throw e;
        }
    }

    /** A palmtop has a disk in its memory and a slot for a memory card, its drive A. */
    public RunningComputer startPalmtop(ComputerHost owner, ItemStack item, ItemStack card, byte[] cmos) throws IOException {
        Disk disk = disks.open(item);
        if (disk == null) {
            throw new IOException("its disk is in use");
        }
        List<Disk> cards = new ArrayList<>();
        try {
            cards.add(disks.open(card));
            Machine machine = wake(owner.computerId(), new Machine.Config(Config.XT_SPEED.get(), 640, VideoCard.CGA,
                    List.of(FloppyType.CARD), List.of(disk), List.of(IoPort.COM1), cmos, LocalDateTime::now), cards);
            active.add(owner);
            return new RunningComputer(machine, cmos, workers);
        } catch (IOException | RuntimeException e) {
            closeAll(List.of(disk));
            closeAll(cards);
            throw e;
        }
    }

    private Machine wake(UUID id, Machine.Config config, List<Disk> floppies) throws IOException {
        Path state = states.resolve(id + ".state");
        Machine machine = build(config, floppies);
        if (Files.exists(state)) {
            try (InputStream in = new BufferedInputStream(Files.newInputStream(state))) {
                machine.load(in);
            } catch (IOException | RuntimeException e) {
                TactCraft.LOG.warn("Computer {} cannot continue where it was and boots again: {}", id, e.toString());
                machine = build(config, floppies);
            }
            Files.delete(state);
        }
        return machine;
    }

    /** Whether a computer will go on where it was. */
    public boolean isAsleep(UUID id) { return Files.exists(states.resolve(id + ".state")); }

    /** Forgets what a sleeping computer had in memory: the power failed before it woke. Call when it is ready. */
    public void forget(UUID id) {
        try {
            Files.deleteIfExists(states.resolve(id + ".state"));
        } catch (IOException e) {
            TactCraft.LOG.error("Cannot delete the memory of computer {}", id, e);
        }
    }

    private static Machine build(Machine.Config config, List<Disk> floppies) {
        Machine machine = new Machine(config);
        for (int i = 0; i < floppies.size(); i++) {
            machine.insertFloppy(i, floppies.get(i));
        }
        return machine;
    }

    /** Stops a computer and frees its disks. When asleep, it will continue later; otherwise its memory is lost. */
    public void stop(ComputerHost owner, RunningComputer computer, int drives, boolean asleep) {
        active.remove(owner);
        UUID id = owner.computerId();
        Path state = states.resolve(id + ".state");
        boolean save = asleep && !computer.hasFailed();
        CompletableFuture<Void> done = computer.stop(machine -> {
            try {
                if (save) {
                    Path temporary = states.resolve(id + ".tmp");
                    try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(temporary))) {
                        machine.save(out);
                    }
                    Files.move(temporary, state, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                List<Disk> media = new ArrayList<>(machine.hardDisks());
                for (int i = 0; i < drives; i++) {
                    media.add(machine.insertFloppy(i, null));
                }
                media.add(machine.insertCard(null));
                media.add(machine.insertTape(null));
                closeAll(media);
            }
        });
        closing.put(id, done.whenComplete((nothing, error) -> {
            if (error != null) {
                TactCraft.LOG.error("Computer {} did not stop cleanly", id, error);
            }
        }));
    }

    private static void closeAll(List<Disk> media) {
        for (Disk disk : media) {
            try {
                DiskStore.close(disk);
            } catch (IOException e) {
                TactCraft.LOG.error("A disk image was not closed cleanly", e);
            }
        }
    }

    private void shutdown() {
        for (CompletableFuture<Void> pending : closing.values()) {
            pending.handle((nothing, error) -> null).join();
        }
        workers.shutdown();
    }
}
