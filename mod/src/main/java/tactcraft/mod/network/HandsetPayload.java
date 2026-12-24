package tactcraft.mod.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import tactcraft.telephone.Tone;

/**
 * Server to client: what the player hears in the handset that they hold.
 *
 * @param key a push button that was just pressed, 0 to 9, * or #, or {@link #NO_KEY}
 */
public record HandsetPayload(boolean lifted, Tone tone, char key) implements CustomPacketPayload {
    public static final char NO_KEY = 0;
    public static final HandsetPayload DOWN = new HandsetPayload(false, Tone.OFF, NO_KEY);
    public static final Type<HandsetPayload> TYPE = new Type<>(tactcraft.mod.TactCraft.id("handset"));
    public static final StreamCodec<ByteBuf, HandsetPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, HandsetPayload::lifted,
            ByteBufCodecs.idMapper(i -> Tone.values()[Math.floorMod(i, Tone.values().length)], Tone::ordinal), HandsetPayload::tone,
            ByteBufCodecs.BYTE.map(b -> (char) (b & 0x7F), c -> (byte) (char) c), HandsetPayload::key, HandsetPayload::new);

    @Override
    public Type<HandsetPayload> type() { return TYPE; }
}
