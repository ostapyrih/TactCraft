package tactcraft.mod.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import tactcraft.telephone.Tone;

/**
 * Server to client: what the speaker of a telephone modem plays. Repeated every second until it is {@link Tone#OFF}.
 *
 * @param key a digit that it has just dialled, or {@link #NO_KEY}
 */
public record ModemSoundPayload(BlockPos pos, Tone tone, char key) implements CustomPacketPayload {
    public static final char NO_KEY = 0;
    public static final Type<ModemSoundPayload> TYPE = new Type<>(tactcraft.mod.TactCraft.id("modem_sound"));
    public static final StreamCodec<ByteBuf, ModemSoundPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ModemSoundPayload::pos,
            ByteBufCodecs.idMapper(i -> Tone.values()[Math.floorMod(i, Tone.values().length)], Tone::ordinal), ModemSoundPayload::tone,
            ByteBufCodecs.BYTE.map(b -> (char) (b & 0x7F), c -> (byte) (char) c), ModemSoundPayload::key, ModemSoundPayload::new);

    @Override
    public Type<ModemSoundPayload> type() { return TYPE; }
}
