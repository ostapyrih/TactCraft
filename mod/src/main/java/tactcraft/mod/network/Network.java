package tactcraft.mod.network;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.client.ClientAccess;

public final class Network {
    private static final double REACH = 2;

    private Network() { }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("2");
        registrar.playToClient(ScreenPayload.TYPE, ScreenPayload.CODEC,
                (payload, context) -> ClientAccess.receiveScreen(payload));
        registrar.playToClient(SoundPayload.TYPE, SoundPayload.CODEC,
                (payload, context) -> ClientAccess.receiveSound(payload));
        registrar.playToServer(KeyPayload.TYPE, KeyPayload.CODEC, Network::receiveKey);
    }

    private static void receiveKey(KeyPayload payload, IPayloadContext context) {
        Player player = context.player();
        BlockPos pos = payload.pos();
        // The distance check comes first: it keeps clients from loading chunks.
        if (!player.isSpectator() && player.canInteractWithBlock(pos, REACH)
                && player.level().getBlockEntity(pos) instanceof PcCaseBlockEntity computer) {
            computer.key(payload.scanCode() & 0xFF);
        }
    }
}
