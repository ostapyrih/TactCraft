package tactcraft.mod.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import tactcraft.mod.TactCraft;
import tactcraft.mod.tv.TvKey;

/** A key of the remote control in a player's hand. */
public record TvKeyPayload(boolean offHand, TvKey key) implements CustomPacketPayload {
    public static final Type<TvKeyPayload> TYPE = new Type<>(TactCraft.id("tv_key"));
    public static final StreamCodec<ByteBuf, TvKeyPayload> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, TvKeyPayload::offHand,
            ByteBufCodecs.BYTE.map(i -> TvKey.values()[Math.clamp(i, 0, TvKey.values().length - 1)], key -> (byte) key.ordinal()), TvKeyPayload::key,
            TvKeyPayload::new);

    @Override
    public Type<TvKeyPayload> type() { return TYPE; }
}
