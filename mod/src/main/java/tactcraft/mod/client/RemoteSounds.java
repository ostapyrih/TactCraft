package tactcraft.mod.client;

import it.unimi.dsi.fastutil.floats.FloatArrayList;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.BufferUtils;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.network.SoundPayload;

/** Sounds of the computers nearby, by position of the case. Each one takes a single channel of the game. */
final class RemoteSounds {
    /** The game has about eight channels for such sounds and needs some for music. */
    private static final int MAX_PLAYING = 5;
    private static final double RANGE = 16, HUM_RANGE = 8, FORGET = 32;
    private static final int RETRY_TICKS = 20;
    private static final Map<Place, RemoteSound> SOUNDS = new HashMap<>();
    private static final Map<String, float[]> CLIPS = new HashMap<>();

    private record Place(BlockPos pos, int shelf) { }

    private RemoteSounds() { }

    static void receive(SoundPayload payload) {
        Place place = new Place(payload.pos(), payload.shelf());
        RemoteSound sound = SOUNDS.get(place);
        if (sound == null) {
            if (!payload.state().on()) {
                return;
            }
            sound = new RemoteSound(payload.pos());
            SOUNDS.put(place, sound);
        }
        sound.mixer.receive(payload);
    }

    static void clear() {
        Minecraft.getInstance().execute(() -> {
            SOUNDS.values().forEach(RemoteSound::silence);
            SOUNDS.clear();
        });
    }

    /** Resource packs changed. */
    static void reload() { CLIPS.clear(); }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (SOUNDS.isEmpty() || mc.level == null || mc.isPaused()) {
            return;
        }
        Vec3 ear = mc.gameRenderer.getMainCamera().getPosition();
        SOUNDS.values().removeIf(sound -> {
            sound.distance = Math.sqrt(ear.distanceToSqr(Vec3.atCenterOf(sound.pos)));
            boolean gone = sound.distance > FORGET || sound.mixer.isFinished();
            if (gone) {
                sound.silence();
            }
            return gone;
        });
        List<RemoteSound> nearest = SOUNDS.values().stream()
                .sorted(Comparator.comparingDouble(sound -> sound.distance)).toList();
        for (int i = 0; i < nearest.size(); i++) {
            RemoteSound sound = nearest.get(i);
            if (i < MAX_PLAYING && sound.distance < RANGE) {
                sound.play(mc);
            } else {
                sound.silence();
            }
        }
    }

    private static float[] clip(String name) {
        return CLIPS.computeIfAbsent(name, key -> {
            FloatArrayList samples = new FloatArrayList();
            try (InputStream in = Minecraft.getInstance().getResourceManager().open(TactCraft.id("sounds/" + key + ".ogg"));
                 JOrbisAudioStream ogg = new JOrbisAudioStream(in)) {
                while (ogg.readChunk(samples::add)) { }
            } catch (IOException e) {
                TactCraft.LOG.warn("Cannot load the sound {}: {}", key, e.toString());
            }
            return samples.toFloatArray();
        });
    }

    private static final class RemoteSound {
        private final BlockPos pos;
        private final ComputerMixer mixer = new ComputerMixer(RemoteSounds::clip);
        private double distance;
        private Playing playing;
        private int retry;

        RemoteSound(BlockPos pos) {
            this.pos = pos;
        }

        void play(Minecraft mc) {
            // The game already fades with distance; this makes the hum fade twice as fast.
            mixer.setHum((float) (Math.max(0, 1 - distance / HUM_RANGE) / (1 - distance / RANGE)));
            // The game drops a stream that ran dry, for example after a long freeze.
            if (retry > 0) {
                retry--;
            } else if (playing == null || !mc.getSoundManager().isActive(playing)) {
                silence();
                playing = new Playing(pos, mixer);
                mc.getSoundManager().play(playing);
                retry = RETRY_TICKS;
            }
        }

        void silence() {
            if (playing != null) {
                Minecraft.getInstance().getSoundManager().stop(playing);
                playing = null;
                retry = 0;
            }
        }
    }

    private static final class Playing extends AbstractTickableSoundInstance {
        private final ComputerMixer mixer;

        Playing(BlockPos pos, ComputerMixer mixer) {
            super(Registry.SOUND_COMPUTER.get(), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            this.mixer = mixer;
            x = pos.getX() + 0.5;
            y = pos.getY() + 0.5;
            z = pos.getZ() + 0.5;
            looping = true;
        }

        @Override
        public void tick() { }

        @Override
        public CompletableFuture<AudioStream> getStream(SoundBufferLibrary library, Sound sound, boolean loop) {
            return CompletableFuture.completedFuture(new MixerStream(mixer));
        }
    }

    /** Hands out short pieces: the game keeps four in advance, and they are the delay of the sound. */
    private static final class MixerStream implements AudioStream {
        private static final AudioFormat FORMAT = new AudioFormat(ComputerMixer.RATE, 16, 1, true, false);
        private final float[] piece = new float[ComputerMixer.RATE * 7 / 100];
        private final ComputerMixer mixer;

        MixerStream(ComputerMixer mixer) {
            this.mixer = mixer;
        }

        @Override
        public AudioFormat getFormat() { return FORMAT; }

        @Override
        public ByteBuffer read(int size) {
            mixer.render(piece);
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
