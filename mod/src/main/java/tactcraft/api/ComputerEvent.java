package tactcraft.api;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;

/** Something happened to a computer, also to a palmtop. Programs in it learn nothing about players. */
public abstract class ComputerEvent extends Event {
    private final ServerLevel level;
    private final BlockPos pos;
    private final UUID computer;

    protected ComputerEvent(ServerLevel level, BlockPos pos, UUID computer) {
        this.level = level;
        this.pos = pos;
        this.computer = computer;
    }

    public ServerLevel level() { return level; }

    /** Its chunk may be on its way out, so look at blocks only after {@code level.isLoaded(pos)}. */
    public BlockPos pos() { return pos; }

    public UUID computer() { return computer; }

    /** It runs: somebody switched it on, or its chunk was loaded again. */
    public static final class Started extends ComputerEvent {
        private final boolean awake;

        public Started(ServerLevel level, BlockPos pos, UUID computer, boolean awake) {
            super(level, pos, computer);
            this.awake = awake;
        }

        /** Whether it goes on where it was before {@link Stopped#isAsleep}. Otherwise it boots. */
        public boolean isAwakened() { return awake; }
    }

    /** It does not run any more. */
    public static final class Stopped extends ComputerEvent {
        private final boolean asleep;

        public Stopped(ServerLevel level, BlockPos pos, UUID computer, boolean asleep) {
            super(level, pos, computer);
            this.asleep = asleep;
        }

        /** Whether it keeps its memory: its chunk is unloaded, the server stops, or the lid of a palmtop is closed. */
        public boolean isAsleep() { return asleep; }
    }

    /** Somebody sits down at it: the screen fills theirs. */
    public static final class Seated extends ComputerEvent {
        private final ServerPlayer player;

        public Seated(ServerLevel level, BlockPos pos, UUID computer, ServerPlayer player) {
            super(level, pos, computer);
            this.player = player;
        }

        public ServerPlayer player() { return player; }
    }

    /** They got up, left the game or went away, or the computer is gone. Every {@link Seated} has one. */
    public static final class Left extends ComputerEvent {
        private final ServerPlayer player;

        public Left(ServerLevel level, BlockPos pos, UUID computer, ServerPlayer player) {
            super(level, pos, computer);
            this.player = player;
        }

        public ServerPlayer player() { return player; }
    }
}
