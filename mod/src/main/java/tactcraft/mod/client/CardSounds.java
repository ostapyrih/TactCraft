package tactcraft.mod.client;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.network.CardSoundPayload;
import tactcraft.mod.sound.SoundOutput;

/** What the speakers and televisions nearby play for sound cards. Each one takes a single channel of the game. */
final class CardSounds {
    static final int MAX_PLAYING = 2;
    private static final double RANGE = 16, FORGET = 32;
    private static final Map<BlockPos, Output> OUTPUTS = new HashMap<>();

    private static final class Output {
        private final CardMixer mixer = new CardMixer();
        private final StreamedSound sound;
        private double distance;

        Output(BlockPos pos) {
            sound = new StreamedSound(pos, CardMixer.RATE, mixer::render);
        }
    }

    private CardSounds() { }

    static void receive(CardSoundPayload payload) { OUTPUTS.computeIfAbsent(payload.output(), Output::new).mixer.receive(payload); }

    static void clear() {
        Minecraft.getInstance().execute(() -> {
            OUTPUTS.values().forEach(output -> output.sound.stop());
            OUTPUTS.clear();
        });
    }

    /** Returns how many channels it takes. */
    static int tick() {
        Minecraft mc = Minecraft.getInstance();
        if (OUTPUTS.isEmpty() || mc.level == null || mc.isPaused()) {
            return 0;
        }
        Vec3 ear = mc.gameRenderer.getMainCamera().getPosition();
        OUTPUTS.entrySet().removeIf(entry -> {
            Output output = entry.getValue();
            output.distance = Math.sqrt(ear.distanceToSqr(Vec3.atCenterOf(entry.getKey())));
            output.mixer.setLoudness(mc.level.getBlockEntity(entry.getKey()) instanceof SoundOutput device ? device.loudness() : 0);
            if (output.distance > FORGET) {
                output.sound.stop();
            }
            return output.distance > FORGET;
        });
        List<Output> nearest = OUTPUTS.values().stream().filter(output -> !output.mixer.isSilent())
                .sorted(Comparator.comparingDouble(output -> output.distance)).limit(MAX_PLAYING).toList();
        int playing = 0;
        for (Output output : OUTPUTS.values()) {
            if (nearest.contains(output) && output.distance < RANGE) {
                output.sound.keepPlaying();
                playing++;
            } else {
                output.sound.stop();
            }
        }
        return playing;
    }
}
