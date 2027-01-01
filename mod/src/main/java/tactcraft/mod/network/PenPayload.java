package tactcraft.mod.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client to server: the pen on the display of a palmtop.
 *
 * @param x 0 to 639
 * @param y 0 to 199
 * @param down whether it touches the display
 */
public record PenPayload(BlockPos pos, short x, short y, boolean down) implements CustomPacketPayload {
    public static final Type<PenPayload> TYPE = new Type<>(tactcraft.mod.TactCraft.id("pen"));
    public static final StreamCodec<ByteBuf, PenPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, PenPayload::pos, ByteBufCodecs.SHORT, PenPayload::x, ByteBufCodecs.SHORT, PenPayload::y,
            ByteBufCodecs.BOOL, PenPayload::down, PenPayload::new);

    @Override
    public Type<PenPayload> type() { return TYPE; }
}
