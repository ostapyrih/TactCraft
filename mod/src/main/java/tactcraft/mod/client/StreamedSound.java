package tactcraft.mod.client;

import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import org.lwjgl.BufferUtils;
import tactcraft.mod.Registry;

/** A sound at a place in the world that is made while it plays. */
final class StreamedSound {
    private static final int RETRY_TICKS = 20;
    private final BlockPos pos;
    private final int rate, pieceMillis;
    private final Consumer<float[]> mixer;
    private Playing playing;
    private int retry;

    /** @param mixer fills the next piece with samples from -1 to 1, on the sound thread */
    StreamedSound(BlockPos pos, int rate, Consumer<float[]> mixer) { this(pos, rate, 70, mixer); }

    /**
     * @param pos null for one at the ear
     * @param pieceMillis four times this is the delay
     */
    StreamedSound(BlockPos pos, int rate, int pieceMillis, Consumer<float[]> mixer) {
        this.pieceMillis = pieceMillis;
        this.pos = pos;
        this.rate = rate;
        this.mixer = mixer;
    }

    /** Call it every tick. The game drops a stream that ran dry, for example after a long freeze. */
    void keepPlaying() {
        var sounds = Minecraft.getInstance().getSoundManager();
        if (retry > 0) {
            retry--;
        } else if (playing == null || !sounds.isActive(playing)) {
            stop();
            playing = new Playing();
            sounds.play(playing);
            retry = RETRY_TICKS;
        }
    }

    void stop() {
        if (playing != null) {
            Minecraft.getInstance().getSoundManager().stop(playing);
            playing = null;
            retry = 0;
        }
    }

    private final class Playing extends AbstractTickableSoundInstance {
        Playing() {
            super(Registry.SOUND_COMPUTER.get(), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            if (pos == null) {
                relative = true;
                attenuation = Attenuation.NONE;
            } else {
                x = pos.getX() + 0.5;
                y = pos.getY() + 0.5;
                z = pos.getZ() + 0.5;
            }
            looping = true;
        }

        @Override
        public void tick() { }

        @Override
        public CompletableFuture<AudioStream> getStream(SoundBufferLibrary library, Sound sound, boolean loop) {
            return CompletableFuture.completedFuture(new Stream());
        }
    }

    /** Hands out short pieces: the game keeps four in advance, and they are the delay of the sound. */
    private final class Stream implements AudioStream {
        private final AudioFormat format = new AudioFormat(rate, 16, 1, true, false);
        private final float[] piece = new float[rate * pieceMillis / 1000];

        @Override
        public AudioFormat getFormat() { return format; }

        @Override
        public ByteBuffer read(int size) {
            mixer.accept(piece);
            ByteBuffer out = BufferUtils.createByteBuffer(piece.length * 2);
            for (float sample : piece) {
                out.putShort((short) (sample * Short.MAX_VALUE));
            }
            return out.flip();
        }

        @Override
        public void close() { }
    }
}
