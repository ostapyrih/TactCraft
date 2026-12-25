package tactcraft.mod.telephone;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Who hears whom over a telephone. The threads of the voice chat read it. */
public final class Conversations {
    private static final Map<UUID, UUID> LISTENERS = new ConcurrentHashMap<>();

    private static final Map<UUID, Double> QUALITY = new ConcurrentHashMap<>();

    private Conversations() { }

    /** From now on the listener hears what the speaker says. */
    public static void join(UUID speaker, UUID listener) { LISTENERS.put(speaker, listener); }

    public static void end(UUID speaker) {
        LISTENERS.remove(speaker);
        QUALITY.remove(speaker);
    }

    /** Sets how much of a speaker's voice gets through, 0 to 1. Without this all of it does. */
    public static void quality(UUID player, double quality) { QUALITY.put(player, quality); }

    /** How much of what one says the other one hears. The worse of the two radios decides. */
    public static double quality(UUID speaker, UUID listener) {
        return Math.min(QUALITY.getOrDefault(speaker, 1.0), QUALITY.getOrDefault(listener, 1.0));
    }

    /** Who hears this player, or null. */
    public static UUID listener(UUID speaker) { return LISTENERS.get(speaker); }
}
