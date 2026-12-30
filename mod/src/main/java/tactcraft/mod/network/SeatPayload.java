package tactcraft.mod.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client to server: somebody sat down at a computer, or got up. */
public record SeatPayload(BlockPos pos, boolean seated) implements CustomPacketPayload {
    public static final Type<SeatPayload> TYPE = new Type<>(tactcraft.mod.TactCraft.id("seat"));
    public static final StreamCodec<ByteBuf, SeatPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, SeatPayload::pos, ByteBufCodecs.BOOL, SeatPayload::seated, SeatPayload::new);

    @Override
    public Type<SeatPayload> type() { return TYPE; }
}
