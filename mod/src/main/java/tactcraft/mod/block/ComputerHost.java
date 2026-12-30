package tactcraft.mod.block;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import tactcraft.api.ComputerEvent;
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

    /** Tells other mods. @param awake whether it goes on where it was */
    default void reportStart(boolean awake) {
        NeoForge.EVENT_BUS.post(new ComputerEvent.Started((ServerLevel) getLevel(), getBlockPos(), computerId(), awake));
    }

    default void reportStop(boolean asleep) {
        NeoForge.EVENT_BUS.post(new ComputerEvent.Stopped((ServerLevel) getLevel(), getBlockPos(), computerId(), asleep));
    }

    SerialPorts serial();

    /** What sits at a port, see {@link CaseBack}. */
    CaseBack.Card card(int position);

    void cablesChanged();

    /** A key event from a player, as an XT scan code. */
    void key(int scanCode);

    /** Types a text that a player brought from elsewhere. */
    void paste(String text);

    /** Whether a mouse is connected, also for clients. */
    default boolean hasMouse() { return false; }

    /** @param x to the right @param y down @param buttons bit 0 left, bit 1 right */
    default void mouse(int x, int y, int buttons) { }

    void togglePower(Player player);

    /** Gives the memory card out of a slot in the computer itself. */
    default void ejectCard(Player player) { }

    void reset();

    /** Freezes the machine until the chunk or the server comes back. */
    void sleep();
}
