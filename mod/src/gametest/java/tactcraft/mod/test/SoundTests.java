package tactcraft.mod.test;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import tactcraft.emulator.HeadMove;
import tactcraft.mod.TactCraft;
import tactcraft.mod.client.ComputerMixer;
import tactcraft.mod.network.SoundPayload;

/** The mixer needs no sound card, so it is tested here with made-up recordings. */
@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class SoundTests {
    private static final int RATE = ComputerMixer.RATE;

    private SoundTests() { }

    private static SoundPayload payload(int tick, boolean on, float hz, HeadMove... moves) {
        return new SoundPayload(BlockPos.ZERO, 0, tick, 100, new SoundPayload.State(on, on, 0, hz), List.of(moves));
    }

    private static float[] seconds(ComputerMixer mixer, double seconds) {
        float[] out = new float[(int) (seconds * RATE)];
        mixer.render(out);
        return out;
    }

    @GameTest(template = "empty")
    public static void speakerPlaysTheExactPitch(GameTestHelper test) {
        ComputerMixer mixer = new ComputerMixer(name -> new float[0]);
        mixer.receive(payload(0, true, 1193));
        seconds(mixer, 0.2);
        float[] sound = seconds(mixer, 1);
        int rises = 0;
        for (int i = 1; i < sound.length; i++) {
            rises += sound[i - 1] < 0 && sound[i] >= 0 ? 1 : 0;
        }
        test.assertTrue(Math.abs(rises - 1193) <= 1, rises + " Hz instead of 1193");
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void everyCylinderIsOneClick(GameTestHelper test) {
        ComputerMixer mixer = new ComputerMixer(name -> name.startsWith("floppy_step") ? new float[] {1} : new float[0]);
        mixer.receive(payload(0, true, 0, new HeadMove(false, 0, 39, 10)));
        float[] sound = seconds(mixer, 1);
        int clicks = 0, last = 0;
        for (int i = 0; i < sound.length; i++) {
            if (sound[i] > 0.1F) {
                test.assertTrue(clicks == 0 || Math.abs(i - last - RATE * 6 / 1000) <= 2, "uneven step after " + (i - last));
                last = i;
                clicks++;
            }
        }
        test.assertTrue(clicks == 39, clicks + " clicks");
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void fallsSilentAfterSwitchingOff(GameTestHelper test) {
        ComputerMixer mixer = new ComputerMixer(name -> {
            float[] clip = new float[RATE];
            java.util.Arrays.fill(clip, 0.5F);
            return clip;
        });
        mixer.receive(payload(0, true, 0));
        seconds(mixer, 3);
        test.assertFalse(mixer.isFinished(), "it is on");
        mixer.receive(payload(60, false, 0));
        seconds(mixer, 4);
        test.assertTrue(mixer.isFinished(), "still sounds");
        test.succeed();
    }
}
