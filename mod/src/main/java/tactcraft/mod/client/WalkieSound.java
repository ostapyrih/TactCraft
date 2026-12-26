package tactcraft.mod.client;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import org.lwjgl.BufferUtils;
import tactcraft.mod.Registry;
import tactcraft.mod.network.RadioPayload;
import tactcraft.mod.network.StationPayload;
import tactcraft.mod.walkie.Band;
import tactcraft.radio.SpeakerSound;

/** The hiss of the player's own walkie-talkies and of base stations nearby. Voices come through the voice chat and are filtered there. */
final class WalkieSound extends AbstractSoundInstance {
    /** The channel is given back after this long without a sound. */
    private static final int QUIET_TICKS = 40;
    /** By band for the player's own, by position for base stations. */
    private static final Map<Object, WalkieSound> PLAYING = new HashMap<>();

    private final SpeakerSound.Hiss hiss = new SpeakerSound.Hiss(ComputerMixer.RATE);
    private boolean open;
    private int quiet;

    /** @param station null for one's own */
    private WalkieSound(BlockPos station) {
        super(Registry.SOUND_WALKIE.get(), SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
        relative = station == null;
        attenuation = station == null ? Attenuation.NONE : Attenuation.LINEAR;
        if (station != null) {
            x = station.getX() + 0.5;
            y = station.getY() + 0.3;
            z = station.getZ() + 0.5;
        }
        looping = true;
    }

    static void receive(RadioPayload payload) {
        payload.remember();
        play(payload.band(), null, payload);
    }

    static void receive(StationPayload payload) {
        payload.remember();
        play(payload.pos(), payload.pos(), payload.state());
    }

    private static void play(Object key, BlockPos station, RadioPayload payload) {
        WalkieSound sound = PLAYING.get(key);
        if (payload.open() && (sound == null || !Minecraft.getInstance().getSoundManager().isActive(sound))) {
            sound = new WalkieSound(station);
            PLAYING.put(key, sound);
            Minecraft.getInstance().getSoundManager().play(sound);
        }
        if (sound != null) {
            sound.quiet = 0;
            sound.open = payload.open();
            sound.hiss.set(payload.band().isFm(), payload.open(), payload.tones(), payload.quality() / 100.0, payload.volume() / 10.0);
        }
    }

    static void tick() {
        PLAYING.entrySet().removeIf(entry -> {
            WalkieSound sound = entry.getValue();
            boolean done = !sound.open && ++sound.quiet > QUIET_TICKS;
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
            StationPayload.forget();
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
