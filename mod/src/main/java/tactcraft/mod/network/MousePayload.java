package tactcraft.mod.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client to server: the mouse of a computer was moved, or its buttons changed.
 *
 * @param x to the right
 * @param y down
 * @param buttons bit 0 left, bit 1 right
 */
public record MousePayload(BlockPos pos, short x, short y, byte buttons) implements CustomPacketPayload {
    public static final Type<MousePayload> TYPE = new Type<>(tactcraft.mod.TactCraft.id("mouse"));
    public static final StreamCodec<ByteBuf, MousePayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, MousePayload::pos, ByteBufCodecs.SHORT, MousePayload::x, ByteBufCodecs.SHORT, MousePayload::y,
            ByteBufCodecs.BYTE, MousePayload::buttons, MousePayload::new);

    /** The most it moves in one packet. */
    public static final int LIMIT = 1000;

    @Override
    public Type<MousePayload> type() { return TYPE; }
}
