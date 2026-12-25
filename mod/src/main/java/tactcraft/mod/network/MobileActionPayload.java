package tactcraft.mod.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import tactcraft.mod.TactCraft;

/**
 * Client to server: a player uses the mobile telephone in a hand.
 *
 * @param number a telephone number, or a place in a list for READ, DELETE and FORGET
 * @param text a message, or a name for SAVE
 */
public record MobileActionPayload(boolean offHand, Action action, String number, String text) implements CustomPacketPayload {
    public enum Action { POWER, DIAL, ANSWER, HANG_UP, SEND, READ, DELETE, SAVE, FORGET }

    public static final int LONGEST_TEXT = 160;
    public static final Type<MobileActionPayload> TYPE = new Type<>(TactCraft.id("mobile_action"));
    public static final StreamCodec<ByteBuf, MobileActionPayload> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, MobileActionPayload::offHand,
            ByteBufCodecs.idMapper(i -> Action.values()[Math.floorMod(i, Action.values().length)], Action::ordinal), MobileActionPayload::action,
            ByteBufCodecs.stringUtf8(16), MobileActionPayload::number, ByteBufCodecs.stringUtf8(LONGEST_TEXT), MobileActionPayload::text, MobileActionPayload::new);

    /** How many characters a message with this text can have: letters beyond the Latin ones take more room. */
    public static int limit(String text) { return text.chars().allMatch(c -> c < 128) ? LONGEST_TEXT : 70; }

    @Override
    public Type<MobileActionPayload> type() { return TYPE; }
}
