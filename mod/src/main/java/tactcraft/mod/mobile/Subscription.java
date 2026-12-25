package tactcraft.mod.mobile;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * What a SIM card, or a telephone without one, identifies itself with.
 *
 * @param number the one that the network gave it last
 */
public record Subscription(UUID id, String number) {
    public static final Codec<Subscription> CODEC = RecordCodecBuilder.create(i -> i.group(UUIDUtil.CODEC.fieldOf("id").forGetter(Subscription::id),
            Codec.STRING.fieldOf("number").forGetter(Subscription::number)).apply(i, Subscription::new));
    public static final StreamCodec<ByteBuf, Subscription> STREAM_CODEC = StreamCodec.composite(UUIDUtil.STREAM_CODEC, Subscription::id,
            ByteBufCodecs.STRING_UTF8, Subscription::number, Subscription::new);
}
