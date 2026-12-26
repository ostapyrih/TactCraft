package tactcraft.mod.network;

import io.netty.buffer.ByteBuf;
import java.nio.charset.StandardCharsets;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import tactcraft.emulator.PastedText;

/** Client to server: text from the clipboard for the keyboard of a computer, only what {@link PastedText} lets through. */
public record PastePayload(BlockPos pos, String text) implements CustomPacketPayload {
    public static final Type<PastePayload> TYPE = new Type<>(tactcraft.mod.TactCraft.id("paste"));
    public static final StreamCodec<ByteBuf, PastePayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, PastePayload::pos,
            ByteBufCodecs.byteArray(PastedText.LIMIT).map(bytes -> new String(bytes, StandardCharsets.US_ASCII),
                    text -> text.getBytes(StandardCharsets.US_ASCII)), PastePayload::text, PastePayload::new);

    @Override
    public Type<PastePayload> type() { return TYPE; }
}
