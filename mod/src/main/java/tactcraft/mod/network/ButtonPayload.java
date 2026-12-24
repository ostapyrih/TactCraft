package tactcraft.mod.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client to server: somebody pressed a button on a computer: reset, or else the power switch. */
public record ButtonPayload(BlockPos pos, boolean reset) implements CustomPacketPayload {
    public static final Type<ButtonPayload> TYPE = new Type<>(tactcraft.mod.TactCraft.id("button"));
    public static final StreamCodec<ByteBuf, ButtonPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ButtonPayload::pos, ByteBufCodecs.BOOL, ButtonPayload::reset, ButtonPayload::new);

    @Override
    public Type<ButtonPayload> type() { return TYPE; }
}
