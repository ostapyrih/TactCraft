package tactcraft.mod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import tactcraft.mod.network.ScreenPayload;

/** The only client class common code may call, and only on the client. */
public final class ClientAccess {
    private ClientAccess() { }

    public static void openTerminal(BlockPos pcCase) {
        Minecraft.getInstance().setScreen(new TerminalScreen(pcCase));
    }

    public static void receiveScreen(ScreenPayload payload) {
        RemoteScreens.receive(payload);
    }
}
