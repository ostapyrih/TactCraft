package tactcraft.emulator;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;

/**
 * Runs a machine on worker threads for a host with its own main loop. All methods belong to the host
 * thread. When the workers fall behind, the machine skips ticks and slows down; the host never waits.
 */
public final class RunningComputer {
    /** Something done to the machine on its worker thread. */
    public interface Command {
        void run(Machine machine) throws IOException;
    }

    /** What the host can see from outside. */
    public record Output(ScreenFrame frame, double speakerHz, byte[] cmos, Activity activity) { }

    /** What a serial port sent during one tick. */
    public record Sent(IoPort port, List<SerialEvent> events) { }

    /** What a network card sent during one tick. */
    public record SentFrames(IoPort port, List<EthernetFrame> frames) { }

    private final Machine machine;
    private final byte[] cmos;
    private final Executor workers;
    private final ConcurrentLinkedQueue<Command> commands = new ConcurrentLinkedQueue<>();
    private final ConcurrentLinkedQueue<HeadMove> headMoves = new ConcurrentLinkedQueue<>();
    private final List<IoPort> serialPorts, networkPorts;
    private final ConcurrentLinkedQueue<SentFrames> frames = new ConcurrentLinkedQueue<>();
    private final ConcurrentLinkedQueue<Sent> serial = new ConcurrentLinkedQueue<>();
    private final ConcurrentLinkedQueue<CardSound> sounds = new ConcurrentLinkedQueue<>();
    private volatile byte[] synthRegisters;
    private CompletableFuture<Void> work = CompletableFuture.completedFuture(null);
    private volatile Output output;
    private long skippedTicks;
    private boolean stopped;

    /** @param cmos the array given to the machine */
    public RunningComputer(Machine machine, byte[] cmos, Executor workers) {
        this.machine = machine;
        this.cmos = cmos;
        this.workers = workers;
        this.serialPorts = machine.serialPorts();
        this.networkPorts = machine.networkPorts();
        this.output = new Output(machine.frame(), machine.speakerHz(), cmos.clone(), Activity.IDLE);
    }

    /** Waits until the current tick is simulated. Only for tests, whose ticks have no pauses. */
    public void awaitTick() { work.exceptionally(e -> null).join(); }

    /** Starts simulating the next tick unless the last one is still running. */
    public void tick() {
        if (stopped || hasFailed()) {
            return;
        }
        if (work.isDone()) {
            work = CompletableFuture.runAsync(this::simulate, workers);
        } else {
            skippedTicks++;
        }
    }

    /** Queues something to do before the next simulated tick. */
    public void submit(Command command) {
        commands.add(command);
    }

    public Output output() { return output; }

    /** Head movements since the last call. The host must keep calling this. */
    public List<HeadMove> takeHeadMoves() {
        if (headMoves.isEmpty()) {
            return List.of();
        }
        List<HeadMove> taken = new ArrayList<>();
        for (HeadMove move; (move = headMoves.poll()) != null; ) {
            taken.add(move);
        }
        return taken;
    }

    /** What the sound card did in the ticks since the last call. The host must keep calling this. */
    public List<CardSound> takeSounds() {
        if (sounds.isEmpty()) {
            return List.of();
        }
        List<CardSound> taken = new ArrayList<>();
        for (CardSound sound; (sound = sounds.poll()) != null; ) {
            taken.add(sound);
        }
        return taken;
    }

    /** The registers of the synthesizer after all the sounds, or null without a sound card. */
    public byte[] synthRegisters() { return synthRegisters; }

    /** What the serial ports sent since the last call. The host must keep calling this. */
    public List<Sent> takeSerial() {
        if (serial.isEmpty()) {
            return List.of();
        }
        List<Sent> taken = new ArrayList<>();
        for (Sent sent; (sent = serial.poll()) != null; ) {
            taken.add(sent);
        }
        return taken;
    }

    /** What the network cards sent since the last call. The host must keep calling this. */
    public List<SentFrames> takeFrames() {
        if (frames.isEmpty()) {
            return List.of();
        }
        List<SentFrames> taken = new ArrayList<>();
        for (SentFrames sent; (sent = frames.poll()) != null; ) {
            taken.add(sent);
        }
        return taken;
    }

    public long skippedTicks() { return skippedTicks; }

    /** Whether an internal error stopped the machine. */
    public boolean hasFailed() { return work.isCompletedExceptionally(); }

    /** Finishes the current tick and all queued commands, then runs the last command and never ticks again. */
    public CompletableFuture<Void> stop(Command last) {
        if (stopped) {
            return work;
        }
        stopped = true;
        work = work.handle((nothing, error) -> null).thenRunAsync(() -> {
            try {
                runCommands();
            } finally {
                run(last);
            }
        }, workers);
        return work;
    }

    private void simulate() {
        runCommands();
        machine.runTick();
        Output previous = output;
        ScreenFrame frame = machine.frame();
        output = new Output(frame.sameAs(previous.frame()) ? previous.frame() : frame, machine.speakerHz(),
                Arrays.equals(cmos, previous.cmos()) ? previous.cmos() : cmos.clone(), machine.activity());
        headMoves.addAll(machine.headMoves());
        if (machine.hasSoundCard()) {
            CardSound sound = machine.takeSound();
            if (!sound.isEmpty()) {
                sounds.add(sound);
            }
            if (synthRegisters == null || sound.writes().length > 0) {
                synthRegisters = machine.synthRegisters();
            }
        }
        for (IoPort port : serialPorts) {
            List<SerialEvent> events = machine.takeSerial(port);
            if (!events.isEmpty()) {
                serial.add(new Sent(port, events));
            }
        }
        for (IoPort port : networkPorts) {
            List<EthernetFrame> sent = machine.takeFrames(port);
            if (!sent.isEmpty()) {
                frames.add(new SentFrames(port, sent));
            }
        }
    }

    private void runCommands() {
        // What a command submits itself waits for the next tick.
        for (int count = commands.size(); count > 0; count--) {
            run(commands.remove());
        }
    }

    private void run(Command command) {
        try {
            command.run(machine);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
