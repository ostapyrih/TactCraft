package tactcraft.mod.network;

import io.netty.buffer.ByteBuf;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import tactcraft.mod.TactCraft;

/**
 * Server to client: what a mobile telephone of the player does.
 *
 * @param id of its subscription
 * @param bars strength of the signal, 0 to 5
 * @param network its name, or empty
 * @param party the number at the other end, or empty
 */
public record MobilePayload(UUID id, Phase phase, int bars, String network, String party) implements CustomPacketPayload {
    /** NO_NETWORK to READY are without a call; from BUSY on it says how a call ended. */
    public enum Phase {
        OFF, NO_NETWORK, REGISTERING, NOT_ALLOWED, READY, CALLING, RINGING, INCOMING, TALKING, BUSY, ERROR, ABSENT, PAGED, NO_CHANNEL, LOST, ENDED;

        public boolean isCall() { return this == CALLING || this == RINGING || this == INCOMING || this == TALKING; }

        public boolean isOver() { return ordinal() >= BUSY.ordinal(); }
    }

    public static final Type<MobilePayload> TYPE = new Type<>(TactCraft.id("mobile"));
    public static final StreamCodec<ByteBuf, MobilePayload> CODEC = StreamCodec.composite(UUIDUtil.STREAM_CODEC, MobilePayload::id,
            ByteBufCodecs.idMapper(i -> Phase.values()[Math.floorMod(i, Phase.values().length)], Phase::ordinal), MobilePayload::phase,
            ByteBufCodecs.VAR_INT, MobilePayload::bars, ByteBufCodecs.STRING_UTF8, MobilePayload::network,
            ByteBufCodecs.STRING_UTF8, MobilePayload::party, MobilePayload::new);

    private static final Map<UUID, MobilePayload> LATEST = new ConcurrentHashMap<>();

    public static MobilePayload off(UUID id) { return new MobilePayload(id, Phase.OFF, 0, "", ""); }

    /** Only on the client. */
    public static MobilePayload latest(UUID id) { return id == null ? off(UUID.randomUUID()) : LATEST.getOrDefault(id, off(id)); }

    /** Only on the client: the telephone of the player that rings, or null. */
    public static MobilePayload ringing() {
        return LATEST.values().stream().filter(p -> p.phase == Phase.INCOMING).findFirst().orElse(null);
    }

    public void remember() {
        if (phase == Phase.OFF) {
            LATEST.remove(id);
        } else {
            LATEST.put(id, this);
        }
    }

    public static void forget() { LATEST.clear(); }

    @Override
    public Type<MobilePayload> type() { return TYPE; }
}
