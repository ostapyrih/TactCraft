package tactcraft.mod.block;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import tactcraft.emulator.ScreenFrame;
import tactcraft.mod.network.ScreenPayload;

/** Sends the picture of a computer to the players nearby, and only what has changed. */
public final class ScreenSender {
    private static final double WATCH_DISTANCE = 32;

    /** The last frame each player has received. */
    private Map<UUID, ScreenFrame> watchers = new HashMap<>();

    /** @param frame null when the computer is off */
    public void send(ServerLevel level, BlockPos pos, ScreenFrame frame) {
        if (frame == null && watchers.isEmpty()) {
            return;
        }
        Map<UUID, ScreenFrame> next = new HashMap<>();
        for (ServerPlayer player : level.players()) {
            if (!player.blockPosition().closerThan(pos, WATCH_DISTANCE) || !player.connection.hasChannel(ScreenPayload.TYPE)) {
                continue;
            }
            ScreenFrame known = watchers.get(player.getUUID());
            if (frame == null) {
                if (known != null) {
                    player.connection.send(ScreenPayload.off(pos));
                }
                continue;
            }
            next.put(player.getUUID(), frame);
            if (known != frame) {
                player.connection.send(ScreenPayload.of(pos, known, frame));
            }
        }
        watchers = next;
    }
}
