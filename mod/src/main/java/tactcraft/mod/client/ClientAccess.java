package tactcraft.mod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import tactcraft.mod.network.HandsetPayload;
import tactcraft.mod.network.ModemSoundPayload;
import tactcraft.mod.network.RadioPayload;
import tactcraft.mod.network.ScreenPayload;
import tactcraft.mod.network.SoundPayload;

/** The only client class common code may call, and only on the client. */
public final class ClientAccess {
    private ClientAccess() { }

    public static void openTerminal(BlockPos pcCase) {
        Minecraft.getInstance().setScreen(new TerminalScreen(pcCase));
    }

    /** @param pages characters are those of code page 437 */
    public static void openPrintout(java.util.List<String> pages) {
        Minecraft.getInstance().setScreen(new PrintoutScreen(pages));
    }

    public static void receiveScreen(ScreenPayload payload) {
        RemoteScreens.receive(payload);
    }

    public static void receiveSound(SoundPayload payload) {
        RemoteSounds.receive(payload);
    }

    public static void receiveHandset(HandsetPayload payload) {
        HandsetSound.receive(payload);
    }

    public static void receiveRadio(RadioPayload payload) {
        WalkieSound.receive(payload);
    }

    public static void openWalkie(boolean offHand) {
        Minecraft.getInstance().setScreen(new WalkieScreen(offHand));
    }

    public static void receiveModemSound(ModemSoundPayload payload) {
        ModemSound.receive(payload);
    }
}
