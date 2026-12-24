package tactcraft.mod.walkie;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * @param channel counted from 0
 * @param volume 0 to 10
 * @param squelch how strong a signal has to be to open the speaker, 0 to 9; 0 lets the noise through, too
 */
public record WalkieSettings(boolean on, int channel, int volume, int squelch) {
    public static final int MAX_VOLUME = 10, MAX_SQUELCH = 9;
    /** Signal above the noise that opens the speaker, dB for each step of the knob. */
    private static final double SQUELCH_DB = 4;

    public static final Codec<WalkieSettings> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.BOOL.fieldOf("on").forGetter(WalkieSettings::on),
            Codec.INT.fieldOf("channel").forGetter(WalkieSettings::channel),
            Codec.INT.fieldOf("volume").forGetter(WalkieSettings::volume),
            Codec.INT.fieldOf("squelch").forGetter(WalkieSettings::squelch)).apply(i, WalkieSettings::new));
    public static final StreamCodec<ByteBuf, WalkieSettings> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, WalkieSettings::on, ByteBufCodecs.VAR_INT, WalkieSettings::channel,
            ByteBufCodecs.VAR_INT, WalkieSettings::volume, ByteBufCodecs.VAR_INT, WalkieSettings::squelch, WalkieSettings::new);

    static WalkieSettings usual(Band band) { return new WalkieSettings(false, band.usualChannel(), 7, 1); }

    /** The same with every value possible. */
    public WalkieSettings within(Band band) {
        return new WalkieSettings(on, Math.clamp(channel, 0, band.channels() - 1), Math.clamp(volume, 0, MAX_VOLUME),
                Math.clamp(squelch, 0, MAX_SQUELCH));
    }

    boolean opensAt(double aboveNoise) { return squelch == 0 || aboveNoise >= squelch * SQUELCH_DB; }
}
