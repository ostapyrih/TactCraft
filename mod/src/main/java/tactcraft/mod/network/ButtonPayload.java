package tactcraft.mod.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client to server: somebody pressed a button on a computer. */
public record ButtonPayload(BlockPos pos, Button button) implements CustomPacketPayload {
    /** EJECT_CARD is for the slot of a palmtop, SPEED for a terminal. */
    public enum Button { POWER, RESET, EJECT_CARD, SPEED }

    public static final Type<ButtonPayload> TYPE = new Type<>(tactcraft.mod.TactCraft.id("button"));
    public static final StreamCodec<ByteBuf, ButtonPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ButtonPayload::pos, ByteBufCodecs.idMapper(i -> Button.values()[Math.floorMod(i, Button.values().length)], Button::ordinal), ButtonPayload::button, ButtonPayload::new);

    @Override
    public Type<ButtonPayload> type() { return TYPE; }
}
