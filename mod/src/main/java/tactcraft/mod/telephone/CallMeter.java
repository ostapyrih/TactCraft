package tactcraft.mod.telephone;

import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.NeoForge;
import tactcraft.api.CallEvent;
import tactcraft.api.CallEvent.Caller;

/** Reports the calls of one telephone to other mods, and asks them whether a call may go on. */
public final class CallMeter {
    private Caller caller;
    private UUID call;
    private int ticks;

    /** Call every tick while they talk. Returns null, or why the call has to end; then hang up. */
    public Component talk(Caller who) {
        CallEvent.Asking event = null;
        if (call == null) {
            call = UUID.randomUUID();
            caller = who;
            ticks = 0;
            event = new CallEvent.Connected(call, who);
        } else if (++ticks % 20 == 0) {
            event = new CallEvent.Continues(call, caller, ticks / 20);
        }
        if (event == null || !NeoForge.EVENT_BUS.post(event).isCanceled()) {
            return null;
        }
        if (event instanceof CallEvent.Connected) {
            call = null;
        }
        return event.reason() != null ? event.reason() : Component.translatable("message.tactcraft.call_refused");
    }

    /** Nobody talks any more. Does nothing when nobody has. */
    public void end() {
        if (call != null) {
            CallEvent event = new CallEvent.Ended(call, caller, ticks);
            call = null;
            NeoForge.EVENT_BUS.post(event);
        }
    }
}
