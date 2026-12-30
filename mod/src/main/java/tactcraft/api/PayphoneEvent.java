package tactcraft.api;

import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;

/** Somebody has lifted the handset of a payphone. For those who charge for calls in their own way. */
public final class PayphoneEvent extends Event {
    private final ServerPlayer player;
    private final UUID line;
    private boolean free;

    public PayphoneEvent(ServerPlayer player, UUID line) {
        this.player = player;
        this.line = line;
    }

    public ServerPlayer player() { return player; }

    public UUID line() { return line; }

    /** Until the handset is down it works without coins, and takes none. */
    public void setFree(boolean value) { free = value; }

    public boolean isFree() { return free; }
}
