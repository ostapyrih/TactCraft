package tactcraft.mod.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import tactcraft.emulator.ScreenDelta;
import tactcraft.emulator.ScreenFrame;
import tactcraft.emulator.VideoCard;

/**
 * Server to client: a change on the screen of a computer.
 *
 * @param frame registers of the new frame; its data is empty here
 * @param size length of the new data
 * @param delta difference from the data the client already has
 * @param off the computer is not running
 */
public record ScreenPayload(BlockPos pos, ScreenFrame frame, int size, byte[] delta, boolean off)
        implements CustomPacketPayload {
    public static final Type<ScreenPayload> TYPE = new Type<>(tactcraft.mod.TactCraft.id("screen"));
    private static final int MAX_SIZE = 1000 * 600 + 768;
    private static final byte[] NOTHING = new byte[0];

    public static final StreamCodec<RegistryFriendlyByteBuf, ScreenPayload> CODEC =
            StreamCodec.ofMember(ScreenPayload::write, ScreenPayload::read);

    /** @param known the last frame the client received, or null */
    public static ScreenPayload of(BlockPos pos, ScreenFrame known, ScreenFrame frame) {
        byte[] before = known == null ? NOTHING : known.data();
        return new ScreenPayload(pos, withData(frame, NOTHING), frame.data().length,
                ScreenDelta.encode(before, frame.data()), false);
    }

    public static ScreenPayload off(BlockPos pos) {
        return new ScreenPayload(pos, ScreenFrame.blank(VideoCard.CGA), 0, NOTHING, true);
    }

    /** The complete new frame, given the one before. */
    public ScreenFrame apply(ScreenFrame known) {
        return withData(frame, ScreenDelta.apply(known == null ? NOTHING : known.data(), delta, size));
    }

    private static ScreenFrame withData(ScreenFrame f, byte[] data) {
        return new ScreenFrame(f.card(), f.mode(), f.palette(), f.columns(), f.cursor(), data);
    }

    private void write(RegistryFriendlyByteBuf out) {
        out.writeBlockPos(pos);
        out.writeBoolean(off);
        out.writeEnum(frame.card());
        out.writeByte(frame.mode());
        out.writeVarInt(frame.palette());
        out.writeVarInt(frame.columns());
        out.writeShort(frame.cursor());
        out.writeVarInt(size);
        out.writeByteArray(delta);
    }

    private static ScreenPayload read(RegistryFriendlyByteBuf in) {
        BlockPos pos = in.readBlockPos();
        boolean off = in.readBoolean();
        ScreenFrame frame = new ScreenFrame(in.readEnum(VideoCard.class), in.readUnsignedByte(), in.readVarInt(),
                in.readVarInt(), in.readShort(), NOTHING);
        int size = in.readVarInt();
        if (size < 0 || size > MAX_SIZE) {
            throw new io.netty.handler.codec.DecoderException("bad screen size " + size);
        }
        return new ScreenPayload(pos, frame, size, in.readByteArray(MAX_SIZE * 2), off);
    }

    @Override
    public Type<ScreenPayload> type() { return TYPE; }
}
