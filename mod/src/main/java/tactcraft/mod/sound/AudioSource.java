package tactcraft.mod.sound;

import net.minecraft.core.BlockPos;

/** Whatever has a 3.5 mm socket where sound comes out. */
public interface AudioSource {
    BlockPos getBlockPos();

    boolean hasAudioSocket();

    /** What is at its socket, or null. */
    BlockPos soundOutput();

    /** Returns false when something else has the socket. */
    boolean attachSound(BlockPos output);
}
