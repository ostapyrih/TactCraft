package tactcraft.mod.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import tactcraft.mod.TactCraft;
import tactcraft.mod.walkie.WalkieSettings;

/** Client to server: the knobs of the walkie-talkie in one hand were turned. */
public record TunePayload(boolean offHand, WalkieSettings settings) implements CustomPacketPayload {
    public static final Type<TunePayload> TYPE = new Type<>(TactCraft.id("tune"));
    public static final StreamCodec<ByteBuf, TunePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, TunePayload::offHand, WalkieSettings.STREAM_CODEC, TunePayload::settings, TunePayload::new);

    @Override
    public Type<TunePayload> type() { return TYPE; }
}
