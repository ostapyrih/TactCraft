package tactcraft.mod.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import tactcraft.mod.TactCraft;
import tactcraft.mod.walkie.Band;
import tactcraft.mod.walkie.WalkieSettings;

/** Client to server: the knobs of a base station or a jammer were turned. */
public record StationTunePayload(BlockPos pos, Band band, WalkieSettings settings) implements CustomPacketPayload {
    public static final Type<StationTunePayload> TYPE = new Type<>(TactCraft.id("station_tune"));
    public static final StreamCodec<ByteBuf, StationTunePayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, StationTunePayload::pos,
            ByteBufCodecs.VAR_INT.map(i -> Band.values()[Math.floorMod(i, Band.values().length)], Band::ordinal), StationTunePayload::band,
            WalkieSettings.STREAM_CODEC, StationTunePayload::settings, StationTunePayload::new);

    @Override
    public Type<StationTunePayload> type() { return TYPE; }
}
