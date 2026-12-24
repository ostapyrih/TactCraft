package tactcraft.mod.client;

import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.sounds.SoundSource;
import org.lwjgl.BufferUtils;
import tactcraft.mod.Registry;
import tactcraft.mod.network.HandsetPayload;
import tactcraft.telephone.HandsetTones;

/** What the handset at the player's ear plays: dial tone, busy tone, push buttons. Voices come through the voice chat. */
final class HandsetSound extends AbstractSoundInstance {
    private static HandsetSound playing;

    private final HandsetTones tones = new HandsetTones(ComputerMixer.RATE);

    private HandsetSound() {
        super(Registry.SOUND_HANDSET.get(), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        relative = true;
        attenuation = Attenuation.NONE;
        looping = true;
    }

    static void receive(HandsetPayload payload) {
        var sounds = Minecraft.getInstance().getSoundManager();
        if (!payload.lifted()) {
            if (playing != null) {
                sounds.stop(playing);
                playing = null;
            }
            return;
        }
        if (playing == null || !sounds.isActive(playing)) {
            playing = new HandsetSound();
            sounds.play(playing);
        }
        playing.tones.play(payload.tone());
        if (payload.key() != HandsetPayload.NO_KEY) {
            playing.tones.press(payload.key());
        }
    }

    @Override
    public CompletableFuture<AudioStream> getStream(SoundBufferLibrary library, Sound sound, boolean loop) {
        return CompletableFuture.completedFuture(new Stream(tones));
    }

    private record Stream(HandsetTones tones) implements AudioStream {
        private static final AudioFormat FORMAT = new AudioFormat(ComputerMixer.RATE, 16, 1, true, false);
        private static final int PIECE = ComputerMixer.RATE * 6 / 100;

        @Override
        public AudioFormat getFormat() { return FORMAT; }

        @Override
        public ByteBuffer read(int size) {
            ByteBuffer out = BufferUtils.createByteBuffer(PIECE * 2);
            for (int i = 0; i < PIECE; i++) {
                out.putShort((short) (tones.next() * Short.MAX_VALUE));
            }
            return out.flip();
        }

        @Override
        public void close() { }
    }
}
