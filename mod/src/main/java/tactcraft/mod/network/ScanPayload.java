package tactcraft.mod.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import tactcraft.mod.TactCraft;

/**
 * Client to server: a spectrum analyser should show another range, MHz, or play another frequency.
 *
 * @param listening NaN to leave it as it is, 0 for silence
 */
public record ScanPayload(BlockPos pos, double middle, double span, double listening) implements CustomPacketPayload {
    public static final Type<ScanPayload> TYPE = new Type<>(TactCraft.id("scan"));
    public static final StreamCodec<ByteBuf, ScanPayload> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, ScanPayload::pos,
            ByteBufCodecs.DOUBLE, ScanPayload::middle, ByteBufCodecs.DOUBLE, ScanPayload::span, ByteBufCodecs.DOUBLE, ScanPayload::listening, ScanPayload::new);

    @Override
    public Type<ScanPayload> type() { return TYPE; }
}
