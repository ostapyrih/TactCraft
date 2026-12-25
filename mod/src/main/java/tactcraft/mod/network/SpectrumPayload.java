package tactcraft.mod.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import tactcraft.mod.TactCraft;
import tactcraft.mod.radio.Airwaves.Line;
import tactcraft.mod.radio.Airwaves.Scan;

/**
 * Server to client: a line for the screen of a spectrum analyser.
 *
 * @param listening what its loudspeaker plays, MHz, or 0
 * @param levels dBm plus 60, so that -188 to 67 fits into a byte
 */
public record SpectrumPayload(BlockPos pos, double from, double to, double listening, byte[] levels) implements CustomPacketPayload {
    public static final Type<SpectrumPayload> TYPE = new Type<>(TactCraft.id("spectrum"));
    private static final int OFFSET = 60;
    public static final StreamCodec<ByteBuf, SpectrumPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, SpectrumPayload::pos, ByteBufCodecs.DOUBLE, SpectrumPayload::from, ByteBufCodecs.DOUBLE, SpectrumPayload::to,
            ByteBufCodecs.DOUBLE, SpectrumPayload::listening, ByteBufCodecs.byteArray(Scan.STEPS), SpectrumPayload::levels, SpectrumPayload::new);

    public static SpectrumPayload of(BlockPos pos, Line line, double listening) {
        byte[] levels = new byte[line.dbm().length];
        for (int i = 0; i < levels.length; i++) {
            levels[i] = (byte) Math.clamp(Math.round(line.dbm()[i]) + OFFSET, Byte.MIN_VALUE, Byte.MAX_VALUE);
        }
        return new SpectrumPayload(pos, line.from(), line.to(), listening, levels);
    }

    public int dbm(int step) { return levels[step] - OFFSET; }

    @Override
    public Type<SpectrumPayload> type() { return TYPE; }
}
