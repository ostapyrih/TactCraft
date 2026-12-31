package tactcraft.mod.computer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import tactcraft.api.ComputerEvent;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.ComputerHost;

/** Who sits at which computer, for other mods. Clients say so, and the server looks whether it can be true. */
public final class Seats {
    private static final int CHECK_INTERVAL = 20;
    private static final Map<UUID, Seat> TAKEN = new HashMap<>();

    private record Seat(ServerPlayer player, ServerLevel level, BlockPos pos, UUID computer) {
        boolean isStillTaken() {
            return player.isAlive() && !player.hasDisconnected() && player.level() == level && level.isLoaded(pos)
                    && Cables.canReach(player, pos)
                    && level.getBlockEntity(pos) instanceof ComputerHost host && computer.equals(host.computerId());
        }
    }

    private Seats() { }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> leave(event.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> TAKEN.clear());
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> {
            if (!TAKEN.isEmpty() && event.getServer().getTickCount() % CHECK_INTERVAL == 0) {
                List.copyOf(TAKEN.values()).stream().filter(seat -> !seat.isStillTaken()).forEach(seat -> leave(seat.player.getUUID()));
            }
        });
    }

    /** The player can reach the computer. */
    public static void sit(ServerPlayer player, ComputerHost computer) {
        if (computer.computerId() == null) {
            return;  // a rack without a server
        }
        Seat before = TAKEN.get(player.getUUID());
        if (before != null && before.computer.equals(computer.computerId())) {
            return;
        }
        leave(player.getUUID());
        Seat seat = new Seat(player, player.serverLevel(), computer.getBlockPos().immutable(), computer.computerId());
        TAKEN.put(player.getUUID(), seat);
        NeoForge.EVENT_BUS.post(new ComputerEvent.Seated(seat.level, seat.pos, seat.computer, player));
    }

    public static void leave(UUID player) {
        Seat seat = TAKEN.remove(player);
        if (seat != null) {
            NeoForge.EVENT_BUS.post(new ComputerEvent.Left(seat.level, seat.pos, seat.computer, seat.player));
        }
    }
}
