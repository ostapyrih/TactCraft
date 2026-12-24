package tactcraft.mod.telephone;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Who hears whom over a telephone. The threads of the voice chat read it. */
public final class Conversations {
    private static final Map<UUID, UUID> LISTENERS = new ConcurrentHashMap<>();

    private Conversations() { }

    /** From now on the listener hears what the speaker says. */
    static void join(UUID speaker, UUID listener) { LISTENERS.put(speaker, listener); }

    static void end(UUID speaker) { LISTENERS.remove(speaker); }

    /** Who hears this player, or null. */
    public static UUID listener(UUID speaker) { return LISTENERS.get(speaker); }
}
