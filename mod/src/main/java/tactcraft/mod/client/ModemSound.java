package tactcraft.mod.client;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import tactcraft.mod.Registry;
import tactcraft.mod.network.ModemSoundPayload;
import tactcraft.telephone.HandsetTones;
import tactcraft.telephone.Tone;

/** The speaker of a telephone modem in the world. */
final class ModemSound extends AbstractTickableSoundInstance {
    /** Game ticks to go on without news. */
    private static final int PATIENCE = 40, LAST_TONE = 8;
    private static final Map<BlockPos, ModemSound> PLAYING = new HashMap<>();

    private final HandsetTones tones = new HandsetTones(ComputerMixer.RATE);
    private int ticksLeft;

    private ModemSound(BlockPos pos) {
        super(Registry.SOUND_MODEM.get(), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        x = pos.getX() + 0.5;
        y = pos.getY() + 0.2;
        z = pos.getZ() + 0.5;
        looping = true;
    }

    static void receive(ModemSoundPayload payload) {
        ModemSound sound = PLAYING.get(payload.pos());
        boolean silent = payload.tone() == Tone.OFF && payload.key() == ModemSoundPayload.NO_KEY;
        if (sound == null || sound.isStopped()) {
            if (silent) {
                return;
            }
            PLAYING.values().removeIf(ModemSound::isStopped);
            sound = new ModemSound(payload.pos());
            PLAYING.put(payload.pos(), sound);
            Minecraft.getInstance().getSoundManager().play(sound);
        }
        sound.tones.play(payload.tone());
        if (payload.key() != ModemSoundPayload.NO_KEY) {
            sound.tones.press(payload.key());
        }
        // Keys are dialled one after another, so the sound stays for the next one
        sound.ticksLeft = silent ? LAST_TONE : PATIENCE;
    }

    static void clear() {
        PLAYING.values().forEach(ModemSound::stop);
        PLAYING.clear();
    }

    @Override
    public void tick() {
        if (--ticksLeft < 0) {
            stop();
        }
    }

    @Override
    public CompletableFuture<AudioStream> getStream(SoundBufferLibrary library, Sound sound, boolean loop) {
        return CompletableFuture.completedFuture(new ToneStream(tones));
    }
}
