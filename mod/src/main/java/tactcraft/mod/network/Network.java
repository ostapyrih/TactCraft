package tactcraft.mod.network;

import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.client.ClientAccess;

public final class Network {
    private Network() { }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("6");
        registrar.playToClient(ScreenPayload.TYPE, ScreenPayload.CODEC,
                (payload, context) -> ClientAccess.receiveScreen(payload));
        registrar.playToClient(SoundPayload.TYPE, SoundPayload.CODEC,
                (payload, context) -> ClientAccess.receiveSound(payload));
        registrar.playToClient(HandsetPayload.TYPE, HandsetPayload.CODEC,
                (payload, context) -> ClientAccess.receiveHandset(payload));
        registrar.playToClient(ModemSoundPayload.TYPE, ModemSoundPayload.CODEC,
                (payload, context) -> ClientAccess.receiveModemSound(payload));
        registrar.playToServer(KeyPayload.TYPE, KeyPayload.CODEC, (payload, context) ->
                withComputer(payload.pos(), context, computer -> computer.key(payload.scanCode() & 0xFF)));
        registrar.playToServer(ButtonPayload.TYPE, ButtonPayload.CODEC, (payload, context) ->
                withComputer(payload.pos(), context, computer -> {
                    if (payload.reset()) {
                        computer.reset();
                    } else {
                        computer.togglePower(context.player());
                    }
                }));
    }

    private static void withComputer(BlockPos pos, IPayloadContext context, Consumer<PcCaseBlockEntity> action) {
        Player player = context.player();
        // The distance check comes first: it keeps clients from loading chunks.
        if (!player.isSpectator() && player.canInteractWithBlock(pos, Cables.REACH)
                && player.level().getBlockEntity(pos) instanceof PcCaseBlockEntity computer) {
            action.accept(computer);
        }
    }
}
