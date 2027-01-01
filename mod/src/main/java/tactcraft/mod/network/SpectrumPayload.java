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
    /** A signal is looked for this many steps around. */
    private static final int NEAR = 3;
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

    /** The frequency at a place from 0 to 1, rounded to the channels that are usual there. */
    public double at(double place) { return rounded(from + place * (to - from)); }

    /** The frequency of the strongest signal near a place. One between two steps counts as the middle of both. */
    public double signalNear(double place) {
        double step = (to - from) / levels.length;
        int near = (int) Math.max(NEAR, Math.ceil(raster(from) / 2 / step));
        int middle = Math.clamp((int) (place * levels.length), 0, levels.length - 1), best = middle;
        for (int i = Math.max(0, middle - near); i <= Math.min(levels.length - 1, middle + near); i++) {
            best = levels[i] > levels[best] ? i : best;
        }
        double sum = 0, power = 0;
        for (int i = Math.max(0, best - 1); i <= Math.min(levels.length - 1, best + 1); i++) {
            double milliwatts = Math.pow(10, dbm(i) / 10.0);
            power += milliwatts;
            sum += milliwatts * (i + 0.5);
        }
        return rounded(from + sum / power * step);
    }

    public static double raster(double mhz) { return mhz < 30 ? 0.005 : 0.0125; }

    private static double rounded(double mhz) { return Math.round(mhz / raster(mhz)) * raster(mhz); }

    public int dbm(int step) { return levels[step] - OFFSET; }

    @Override
    public Type<SpectrumPayload> type() { return TYPE; }
}
