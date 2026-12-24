package tactcraft.mod.client;

import java.nio.ByteBuffer;
import java.util.EnumMap;
import java.util.Map;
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
import tactcraft.mod.network.RadioPayload;
import tactcraft.mod.walkie.Band;
import tactcraft.radio.SpeakerSound;

/** The hiss of the player's own walkie-talkies. Voices come through the voice chat and are filtered there. */
final class WalkieSound extends AbstractSoundInstance {
    /** The channel is given back after this long without a sound. */
    private static final int QUIET_TICKS = 40;
    private static final Map<Band, WalkieSound> PLAYING = new EnumMap<>(Band.class);

    private final SpeakerSound.Hiss hiss = new SpeakerSound.Hiss(ComputerMixer.RATE);
    private int quiet;

    private WalkieSound() {
        super(Registry.SOUND_WALKIE.get(), SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
        relative = true;
        attenuation = Attenuation.NONE;
        looping = true;
    }

    static void receive(RadioPayload payload) {
        payload.remember();
        WalkieSound sound = PLAYING.get(payload.band());
        if (payload.open() && (sound == null || !Minecraft.getInstance().getSoundManager().isActive(sound))) {
            sound = new WalkieSound();
            PLAYING.put(payload.band(), sound);
            Minecraft.getInstance().getSoundManager().play(sound);
        }
        if (sound != null) {
            sound.quiet = 0;
            sound.hiss.set(payload.band().isFm(), payload.open(), payload.quality() / 100.0, payload.volume() / 10.0);
        }
    }

    static void tick() {
        PLAYING.entrySet().removeIf(entry -> {
            WalkieSound sound = entry.getValue();
            boolean done = !RadioPayload.latest(entry.getKey()).open() && ++sound.quiet > QUIET_TICKS;
            if (done) {
                Minecraft.getInstance().getSoundManager().stop(sound);
            }
            return done;
        });
    }

    static void clear() {
        Minecraft.getInstance().execute(() -> {
            PLAYING.values().forEach(Minecraft.getInstance().getSoundManager()::stop);
            PLAYING.clear();
            for (Band band : Band.values()) {
                RadioPayload.off(band).remember();
            }
        });
    }

    @Override
    public CompletableFuture<AudioStream> getStream(SoundBufferLibrary library, Sound sound, boolean loop) {
        return CompletableFuture.completedFuture(new HissStream(hiss));
    }

    private record HissStream(SpeakerSound.Hiss hiss) implements AudioStream {
        private static final AudioFormat FORMAT = new AudioFormat(ComputerMixer.RATE, 16, 1, true, false);
        private static final int PIECE = ComputerMixer.RATE * 5 / 100;

        @Override
        public AudioFormat getFormat() { return FORMAT; }

        @Override
        public ByteBuffer read(int size) {
            ByteBuffer out = BufferUtils.createByteBuffer(PIECE * 2);
            for (int i = 0; i < PIECE; i++) {
                out.putShort((short) (hiss.next() * Short.MAX_VALUE));
            }
            return out.flip();
        }

        @Override
        public void close() { }
    }
}
