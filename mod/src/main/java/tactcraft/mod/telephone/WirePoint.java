package tactcraft.mod.telephone;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** A block entity where telephone cables end or go on: an exchange, a telephone, a pole, a box on a wall. */
public interface WirePoint {
    /** Where one core of a cable is at a port. */
    record Core(int port, int core) { }

    /**
     * Where a cable goes in, in blocks from the corner.
     *
     * @param out where the cable leaves, or null for a wire in the air
     * @param plug whether there is a plug
     */
    record Socket(Vec3 at, Direction out, boolean plug) { }

    Wires wires();

    /** A free port for a cable, or -1.
     *
     * @param pointed the port under the cross-hair, or -1
     * @param from what is at the other end of the cable, or null when that is not known yet
     */
    int choose(Wire wire, int pointed, WirePoint from);

    /** Where a core goes on, or null where it ends. */
    Core through(int port, int core);

    /** The port where the next cable of the same line would start, or -1. */
    default int next(int port) { return -1; }

    /** Whether lines end here. */
    default boolean isTerminal() { return true; }

    Socket socket(int port);

    /** Saves and tells clients. */
    void wiresChanged();

    BlockPos getBlockPos();

    BlockState getBlockState();

    Level getLevel();
}
