package tactcraft.mod.test;

import io.netty.channel.embedded.EmbeddedChannel;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkChannel;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;
import tactcraft.console.Rom;
import tactcraft.console.Simeiko;
import tactcraft.mod.console.Cartridges;
import tactcraft.mod.console.ConsoleBlockEntity;
import tactcraft.mod.network.ConsolePayloads;

/** Does with what a mock player gets what the client of a real one does with the games on consoles. */
final class TestClient {
    private final ServerPlayer player;
    private ConsolePayloads.Start start;
    Simeiko game;
    int tick;
    /** Of the gamepad that the server has given to this player. */
    int gamepad = -1;

    TestClient(ServerPlayer player) {
        this.player = player;
        Map<ResourceLocation, NetworkChannel> channels = new HashMap<>();
        for (var type : new net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<?>[] {ConsolePayloads.Start.TYPE,
                ConsolePayloads.Tick.TYPE, ConsolePayloads.Stop.TYPE, ConsolePayloads.Play.TYPE, ConsolePayloads.RomFile.TYPE}) {
            channels.put(type.id(), new NetworkChannel(type.id(), "test"));
        }
        ChannelAttributes.setPayloadSetup(player.connection.getConnection(), new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY, channels)));
    }

    private ConsoleBlockEntity console() { return (ConsoleBlockEntity) player.level().getBlockEntity(start.pos()); }

    void press(ConsoleBlockEntity console, int buttons) { console.press(player, (byte) buttons, true); }

    void receive() {
        EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
        channel.runPendingTasks();
        channel.flushOutbound();  // during a tick the server keeps it back
        for (Object message = channel.readOutbound(); message != null; message = channel.readOutbound()) {
            if (message instanceof ClientboundCustomPayloadPacket packet) {
                switch (packet.payload()) {
                    case ConsolePayloads.Start begun -> begin(begun);
                    case ConsolePayloads.Tick step -> {
                        step(step.first(), step.second(), step.reset());
                        if (step.ask()) {
                            send();
                        }
                    }
                    case ConsolePayloads.Stop stop -> {
                        if (stop.ask()) {
                            send();
                        }
                        game = null;
                    }
                    case ConsolePayloads.Play play -> gamepad = play.gamepad();
                    default -> { }
                }
            }
        }
    }

    private void begin(ConsolePayloads.Start begun) {
        start = begun;
        tick = begun.tick();
        try {
            Rom rom = Rom.of(Cartridges.ofTheMod(begun.cartridge()));
            game = begun.state().length > 0 ? Simeiko.load(rom, Cartridges.unpack(begun.state())) : new Simeiko(rom);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        if (begun.battery().length > 0) {
            game.insertBattery(Cartridges.unpack(begun.battery()));
        }
        for (int i = 0; i < begun.ticks().length; i += ConsolePayloads.TICK_BYTES) {
            step(begun.ticks()[i], begun.ticks()[i + 1], begun.ticks()[i + 2] != 0);
        }
    }

    private void step(byte first, byte second, boolean reset) {
        if (reset) {
            game.reset();
        }
        for (int i = 0; i < 3; i++) {
            game.frame(first & 0xFF, second & 0xFF);
        }
        game.takeSound();
        tick++;
    }

    private void send() {
        if (player.level().getBlockEntity(start.pos()) instanceof ConsoleBlockEntity) {
            console().receiveState(player, new ConsolePayloads.State(start.pos(), start.session(), tick, Cartridges.pack(game.save())));
        }
    }

}
