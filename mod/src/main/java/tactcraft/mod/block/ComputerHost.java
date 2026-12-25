package tactcraft.mod.block;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import tactcraft.emulator.RunningComputer;
import tactcraft.emulator.ScreenFrame;

/** A block entity with a computer in it. */
public interface ComputerHost {
    Level getLevel();

    BlockPos getBlockPos();

    /** Names the file with what it had in memory. */
    UUID computerId();

    /** The machine, or null when it is not running. */
    RunningComputer running();

    /** The picture right now, or null when the machine is not running. */
    default ScreenFrame frame() { return running() == null ? null : running().output().frame(); }

    SerialPorts serial();

    /** What sits at a port, see {@link CaseBack}. */
    CaseBack.Card card(int position);

    void cablesChanged();

    /** A key event from a player, as an XT scan code. */
    void key(int scanCode);

    void togglePower(Player player);

    void reset();

    /** Freezes the machine until the chunk or the server comes back. */
    void sleep();
}
