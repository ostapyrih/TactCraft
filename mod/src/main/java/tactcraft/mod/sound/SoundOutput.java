package tactcraft.mod.sound;

import net.minecraft.core.BlockPos;

/** What can be plugged into a sound card: speakers, a television. It remembers the cable; the computer only knows who has taken its socket. */
public interface SoundOutput {
    BlockPos getBlockPos();

    /** The computer at the other end of the audio cable, or null. */
    BlockPos soundSource();

    /** @param computer one whose socket is free, or null to disconnect */
    void connectSound(BlockPos computer);

    /** From 0, also for one that is switched off, to 1. */
    float loudness();
}
