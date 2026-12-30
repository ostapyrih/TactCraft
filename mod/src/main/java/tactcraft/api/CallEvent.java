package tactcraft.api;

import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * A conversation over a telephone line or a mobile network, seen from the one who called: there is one series of events for
 * each call. It begins when somebody answers. Attempts that nobody answers are not reported.
 */
public abstract class CallEvent extends Event {
    public enum Kind { LANDLINE, PAYPHONE, MODEM, MOBILE }

    /**
     * @param line the {@link TactCraftApi#line line} or, for a mobile telephone, the {@link TactCraftApi#subscriber subscriber}
     * @param player who holds the telephone, or null at a modem
     */
    public record Caller(ServerLevel level, UUID line, UUID player, Kind kind) { }

    private final UUID call;
    private final Caller caller;

    protected CallEvent(UUID call, Caller caller) {
        this.call = call;
        this.caller = caller;
    }

    /** The same for all events of one call. */
    public UUID call() { return call; }

    public Caller caller() { return caller; }

    /** One that can end the call. */
    public abstract static class Asking extends CallEvent implements ICancellableEvent {
        private Component reason;

        protected Asking(UUID call, Caller caller) { super(call, caller); }

        /** Ends the call, and tells the caller why. Cancelling alone does it with a general message. */
        public void refuse(Component why) {
            reason = why;
            setCanceled(true);
        }

        /** Null for the general message. */
        public Component reason() { return reason; }
    }

    /** Somebody has answered. If refused, no other event follows. */
    public static final class Connected extends Asking {
        public Connected(UUID call, Caller caller) { super(call, caller); }
    }

    /** Another second has passed. */
    public static final class Continues extends Asking {
        private final int seconds;

        public Continues(UUID call, Caller caller, int seconds) {
            super(call, caller);
            this.seconds = seconds;
        }

        /** Since the call was answered, 1 at first. */
        public int seconds() { return seconds; }
    }

    public static final class Ended extends CallEvent {
        private final int ticks;

        public Ended(UUID call, Caller caller, int ticks) {
            super(call, caller);
            this.ticks = ticks;
        }

        /** How long they talked. */
        public int ticks() { return ticks; }
    }
}
