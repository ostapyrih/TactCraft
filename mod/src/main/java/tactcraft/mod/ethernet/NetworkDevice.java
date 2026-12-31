package tactcraft.mod.ethernet;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import tactcraft.api.EthernetHost;
import tactcraft.emulator.EthernetFrame;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.ethernet.Coax.Node;

/** What network cables go to: the cards of a computer, a hub, or a block of another mod. */
public interface NetworkDevice {
    /** Sockets that a device has at most. */
    int PORTS = 9;

    Node node(int port);

    /** Whether there is a socket for a T-piece. */
    boolean hasBnc(int port);

    /** Whether there is a socket for twisted pair. */
    boolean hasRj45(int port);

    void cablesChanged();

    /** Whether twisted pairs end here that come from cards. */
    default boolean isHub() { return false; }

    /** A state in words. Only a socket for nothing but coax misses a T-piece; twisted pair needs none. */
    default Component text(int port, Coax.State state) {
        return Component.translatable("message.tactcraft.network_" + (state == Coax.State.NO_TEE && hasRj45(port) ? "no_cable"
                : state.name().toLowerCase(java.util.Locale.ROOT)));
    }

    /** Tells a player how the network at a socket is. */
    void describe(Player player, int port);

    /** Frames from the others in the network. Hubs do not care. */
    default void receive(int port, List<EthernetFrame> frames) { }

    /** The device here, or null. */
    static NetworkDevice at(Level level, BlockPos pos) {
        return switch (level.getBlockEntity(pos)) {
            case PcCaseBlockEntity computer -> computer.network();
            case NetworkDevice device -> device;
            case EthernetHost host -> (ForeignEthernet) host.ethernetSockets();
            case null, default -> null;
        };
    }
}
