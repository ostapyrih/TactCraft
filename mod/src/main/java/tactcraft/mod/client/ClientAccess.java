package tactcraft.mod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import tactcraft.mod.network.CardSoundPayload;
import tactcraft.mod.network.HandsetPayload;
import tactcraft.mod.network.ModemSoundPayload;
import tactcraft.mod.network.RadioPayload;
import tactcraft.mod.network.ScreenPayload;
import tactcraft.mod.network.SpectrumPayload;
import tactcraft.mod.network.StationPayload;
import tactcraft.mod.network.SoundPayload;

/** The only client class common code may call, and only on the client. */
public final class ClientAccess {
    private ClientAccess() { }

    public static void openTerminal(BlockPos pcCase) {
        Minecraft.getInstance().setScreen(new TerminalScreen(pcCase));
    }

    public static void receivePicture(tactcraft.mod.network.PrintedPicturePayload payload) { PrintoutScreen.receive(payload); }

    /**
     * @param pages characters are those of code page 437
     * @param pictures the server sends them
     */
    public static void openPrintout(java.util.List<String> pages, java.util.List<String> pictures) {
        Minecraft.getInstance().setScreen(new PrintoutScreen(pages, pictures));
    }

    public static void receiveScreen(ScreenPayload payload) {
        RemoteScreens.receive(payload);
    }

    public static void receiveCardSound(CardSoundPayload payload) { CardSounds.receive(payload); }

    public static void receiveSound(SoundPayload payload) {
        RemoteSounds.receive(payload);
    }

    public static void receiveHandset(HandsetPayload payload) {
        HandsetSound.receive(payload);
    }

    public static void receiveRadio(RadioPayload payload) {
        WalkieSound.receive(payload);
    }

    public static void receiveStation(StationPayload payload) { WalkieSound.receive(payload); }

    public static void receiveRepoTask(tactcraft.mod.network.RepoTaskPayload payload) { RepoClient.receive(payload); }

    public static void receiveSpectrum(SpectrumPayload payload) { Spectra.receive(payload); }

    /** The panel of a base station or a jammer. */
    public static void openRadio(BlockPos pos) { Minecraft.getInstance().setScreen(new RadioScreen(new RadioControls.OnBlock(pos))); }

    public static void openAnalyzer(BlockPos pos) { Minecraft.getInstance().setScreen(new AnalyzerScreen(pos)); }

    /** The keys and the display of the mobile telephone in a hand. */
    public static void openMobile(boolean offHand) { Minecraft.getInstance().setScreen(new MobileScreen(offHand)); }

    public static void openConsole(BlockPos pos, int gamepad) { Minecraft.getInstance().setScreen(new ConsoleScreen(pos, gamepad)); }

    public static void receiveConsole(net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) { ConsoleGames.receive(payload); }

    public static void receivePocket(net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) { PocketGame.receive(payload); }

    public static void openTvRemote(boolean offHand) { Minecraft.getInstance().setScreen(new TvRemoteScreen(offHand)); }

    public static void openWalkie(boolean offHand) {
        Minecraft.getInstance().setScreen(new RadioScreen(new RadioControls.InHand(offHand)));
    }

    public static void receiveModemSound(ModemSoundPayload payload) {
        ModemSound.receive(payload);
    }
}
