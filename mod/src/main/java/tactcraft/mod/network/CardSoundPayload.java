package tactcraft.mod.network;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import tactcraft.emulator.Adpcm;
import tactcraft.emulator.CardSound;

/**
 * Server to client: what a sound card plays through speakers or a television. Music comes as what the program tells the
 * synthesizer, and the client has one of its own.
 *
 * @param output where it sounds
 * @param tick game time
 * @param registers of the synthesizer before all this, for somebody who begins to listen; otherwise empty
 */
public record CardSoundPayload(BlockPos output, int tick, byte[] registers, int[] writes, List<Recording> recordings) implements CustomPacketPayload {
    public static final Type<CardSoundPayload> TYPE = new Type<>(tactcraft.mod.TactCraft.id("card_sound"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CardSoundPayload> CODEC = StreamCodec.ofMember(CardSoundPayload::write, CardSoundPayload::read);
    public static final int REGISTERS = 256;
    public static final byte[] GO_ON = new byte[0], SILENCE = new byte[REGISTERS];
    private static final int TICK_MILLIS = 50, LATEST = 255;
    /** Far more than a program can do in that time. */
    private static final int MAX_WRITES = 4096, MAX_RECORDINGS = 64, MAX_PACKED = 4096;

    /** @param packed see {@link Adpcm} */
    public record Recording(int delayMillis, int rate, int samples, byte[] packed) { }

    /** @param sounds one for each tick, the first of them now */
    public static CardSoundPayload of(BlockPos output, int tick, byte[] registers, List<CardSound> sounds) {
        List<Integer> writes = new ArrayList<>();
        List<Recording> recordings = new ArrayList<>();
        int late = 0;
        for (CardSound sound : sounds) {
            for (int write : sound.writes()) {
                if (writes.size() < MAX_WRITES) {
                    writes.add(Math.min(LATEST, (write >>> 16) + late) << 16 | write & 0xFFFF);
                }
            }
            for (CardSound.Piece piece : sound.pieces()) {
                byte[] packed = Adpcm.pack(piece.samples());
                if (recordings.size() < MAX_RECORDINGS && packed.length <= MAX_PACKED) {
                    recordings.add(new Recording(Math.min(LATEST, piece.delayMillis() + late), piece.rate(), piece.samples().length, packed));
                }
            }
            late += TICK_MILLIS;
        }
        return new CardSoundPayload(output, tick, registers, writes.stream().mapToInt(Integer::intValue).toArray(), recordings);
    }

    private void write(RegistryFriendlyByteBuf out) {
        out.writeBlockPos(output);
        out.writeInt(tick);
        out.writeByteArray(registers);
        out.writeVarInt(writes.length);
        for (int write : writes) {
            out.writeMedium(write);
        }
        out.writeVarInt(recordings.size());
        for (Recording recording : recordings) {
            out.writeByte(recording.delayMillis);
            out.writeVarInt(recording.rate);
            out.writeVarInt(recording.samples);
            out.writeByteArray(recording.packed);
        }
    }

    private static CardSoundPayload read(RegistryFriendlyByteBuf in) {
        BlockPos output = in.readBlockPos();
        int tick = in.readInt();
        byte[] registers = in.readByteArray(REGISTERS);
        int[] writes = new int[Math.min(MAX_WRITES, in.readVarInt())];
        for (int i = 0; i < writes.length; i++) {
            writes[i] = in.readUnsignedMedium();
        }
        List<Recording> recordings = new ArrayList<>();
        for (int count = Math.min(MAX_RECORDINGS, in.readVarInt()); count > 0; count--) {
            recordings.add(new Recording(in.readUnsignedByte(), in.readVarInt(), in.readVarInt(), in.readByteArray(MAX_PACKED)));
        }
        return new CardSoundPayload(output, tick, registers, writes, recordings);
    }

    @Override
    public Type<CardSoundPayload> type() { return TYPE; }
}
