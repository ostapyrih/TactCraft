package tactcraft.mod.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client to server: a key went down or up on the keyboard of a computer, as an XT scan code. */
public record KeyPayload(BlockPos pos, byte scanCode) implements CustomPacketPayload {
    public static final Type<KeyPayload> TYPE = new Type<>(tactcraft.mod.TactCraft.id("key"));
    public static final StreamCodec<ByteBuf, KeyPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, KeyPayload::pos, ByteBufCodecs.BYTE, KeyPayload::scanCode, KeyPayload::new);

    @Override
    public Type<KeyPayload> type() { return TYPE; }
}
