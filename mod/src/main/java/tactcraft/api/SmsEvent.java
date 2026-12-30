package tactcraft.api;

import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * A text message is about to appear on the telephone of its receiver. When cancelled it keeps waiting in the network, those
 * behind it too, and the event comes again half a minute later at the earliest.
 */
public final class SmsEvent extends Event implements ICancellableEvent {
    private final ServerLevel level;
    private final UUID message, sender, receiver;

    public SmsEvent(ServerLevel level, UUID message, UUID sender, UUID receiver) {
        this.level = level;
        this.message = message;
        this.sender = sender;
        this.receiver = receiver;
    }

    public ServerLevel level() { return level; }

    /** The same whenever the event comes for this message. */
    public UUID message() { return message; }

    /** The {@link TactCraftApi#subscriber subscriber} who sent it, or null when a telephone on a cable has called a pager. */
    public UUID sender() { return sender; }

    public UUID receiver() { return receiver; }
}
