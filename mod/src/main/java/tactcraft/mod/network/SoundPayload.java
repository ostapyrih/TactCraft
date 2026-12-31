package tactcraft.mod.network;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import tactcraft.emulator.HeadMove;

/**
 * Server to client: what a computer does that can be heard.
 *
 * @param shelf which computer of a rack
 * @param tick game time, so that the client can put events in their place however they arrive
 * @param ticksOn since the computer was switched on, up to a limit
 */
public record SoundPayload(BlockPos pos, int shelf, int tick, int ticksOn, State state, List<HeadMove> moves)
        implements CustomPacketPayload {
    /** @param motors bit n is set while floppy drive n turns */
    public record State(boolean on, boolean hardDisk, int motors, float speakerHz) {
        public static final State OFF = new State(false, false, 0, 0);
    }

    public static final Type<SoundPayload> TYPE = new Type<>(tactcraft.mod.TactCraft.id("sound"));
    private static final int MAX_MOVES = 255;

    public static final StreamCodec<RegistryFriendlyByteBuf, SoundPayload> CODEC =
            StreamCodec.ofMember(SoundPayload::write, SoundPayload::read);

    private void write(RegistryFriendlyByteBuf out) {
        out.writeBlockPos(pos);
        out.writeByte(shelf);
        out.writeInt(tick);
        out.writeVarInt(ticksOn);
        out.writeBoolean(state.on);
        out.writeBoolean(state.hardDisk);
        out.writeByte(state.motors);
        out.writeFloat(state.speakerHz);
        int count = Math.min(MAX_MOVES, moves.size());
        out.writeByte(count);
        for (HeadMove move : moves.subList(0, count)) {
            out.writeByte(move.drive() | (move.hardDisk() ? 0x80 : 0));
            out.writeVarInt(move.cylinders());
            out.writeVarInt(move.delayMillis());
        }
    }

    private static SoundPayload read(RegistryFriendlyByteBuf in) {
        BlockPos pos = in.readBlockPos();
        int shelf = in.readByte();
        int tick = in.readInt();
        int ticksOn = in.readVarInt();
        State state = new State(in.readBoolean(), in.readBoolean(), in.readUnsignedByte(), in.readFloat());
        int count = in.readUnsignedByte();
        List<HeadMove> moves = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int drive = in.readUnsignedByte();
            moves.add(new HeadMove(drive >= 0x80, drive & 0x7F, in.readVarInt(), in.readVarInt()));
        }
        return new SoundPayload(pos, shelf, tick, ticksOn, state, moves);
    }

    @Override
    public Type<SoundPayload> type() { return TYPE; }
}
