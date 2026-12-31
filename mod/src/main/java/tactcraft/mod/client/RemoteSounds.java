package tactcraft.mod.client;

import it.unimi.dsi.fastutil.floats.FloatArrayList;
import java.io.IOException;
import java.io.InputStream;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.TactCraft;
import tactcraft.mod.network.SoundPayload;

/** Sounds of the computers nearby, by position of the case. Each one takes a single channel of the game. */
final class RemoteSounds {
    /** The game has about eight channels for such sounds and needs some for music. */
    private static final int MAX_PLAYING = 5;
    private static final double RANGE = 16, HUM_RANGE = 8, FORGET = 32;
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

    /** @param taken channels that other sounds of computers use */
    static void tick(int taken) {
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
            if (i < MAX_PLAYING - taken && sound.distance < RANGE) {
                sound.play();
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
        private final StreamedSound sound;

        RemoteSound(BlockPos pos) {
            this.pos = pos;
            sound = new StreamedSound(pos, ComputerMixer.RATE, mixer::render);
        }

        void play() {
            // The game already fades with distance; this makes the hum fade twice as fast.
            mixer.setHum((float) (Math.max(0, 1 - distance / HUM_RANGE) / (1 - distance / RANGE)));
            sound.keepPlaying();
        }

        void silence() { sound.stop(); }
    }
}
