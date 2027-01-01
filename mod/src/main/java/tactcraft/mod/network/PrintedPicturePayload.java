package tactcraft.mod.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import tactcraft.mod.TactCraft;
import tactcraft.mod.printer.Pictures;

/** Server to client: the picture on a sheet that the player is reading. */
public record PrintedPicturePayload(String id, byte[] packed) implements CustomPacketPayload {
    public static final Type<PrintedPicturePayload> TYPE = new Type<>(TactCraft.id("printed_picture"));
    public static final StreamCodec<ByteBuf, PrintedPicturePayload> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(32), PrintedPicturePayload::id,
            ByteBufCodecs.byteArray(Pictures.LARGEST), PrintedPicturePayload::packed, PrintedPicturePayload::new);

    @Override
    public Type<PrintedPicturePayload> type() { return TYPE; }
}
