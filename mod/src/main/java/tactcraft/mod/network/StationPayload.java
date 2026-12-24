package tactcraft.mod.network;

import io.netty.buffer.ByteBuf;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import tactcraft.mod.TactCraft;

/** Server to client: what a base station nearby does. */
public record StationPayload(BlockPos pos, RadioPayload state) implements CustomPacketPayload {
    public static final Type<StationPayload> TYPE = new Type<>(TactCraft.id("station"));
    public static final StreamCodec<ByteBuf, StationPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, StationPayload::pos, RadioPayload.CODEC, StationPayload::state, StationPayload::new);

    /** What the client was told last. The threads of the voice chat read it. */
    private static final Map<BlockPos, RadioPayload> LATEST = new ConcurrentHashMap<>();

    /** Only on the client. Null when the station is off or far away. */
    public static RadioPayload latest(BlockPos pos) { return LATEST.get(pos); }

    public static void forget() { LATEST.clear(); }

    public void remember() {
        if (state.on()) {
            LATEST.put(pos, state);
        } else {
            LATEST.remove(pos);
        }
    }

    @Override
    public Type<StationPayload> type() { return TYPE; }
}
