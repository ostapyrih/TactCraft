package tactcraft.mod.network;

import io.netty.buffer.ByteBuf;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import tactcraft.mod.TactCraft;
import tactcraft.mod.walkie.Band;

/**
 * Server to client: what one walkie-talkie of the player does.
 *
 * @param open whether its speaker plays
 * @param tones whether it plays the tones of a packet, and not a voice
 * @param quality of the sound, percent; the rest is hiss
 * @param meter strength of the signal, 0 to 9
 * @param volume 0 to 10
 */
public record RadioPayload(Band band, boolean on, boolean talking, boolean open, boolean tones, int quality, int meter, int volume)
        implements CustomPacketPayload {
    public static final Type<RadioPayload> TYPE = new Type<>(TactCraft.id("radio"));
    public static final StreamCodec<ByteBuf, RadioPayload> CODEC = StreamCodec.of(
            (buffer, p) -> {
                buffer.writeByte(p.band.ordinal() | (p.on ? 0x10 : 0) | (p.talking ? 0x20 : 0) | (p.open ? 0x40 : 0) | (p.tones ? 0x80 : 0));
                buffer.writeByte(p.quality);
                buffer.writeByte(p.meter);
                buffer.writeByte(p.volume);
            },
            buffer -> {
                int flags = buffer.readByte();
                return new RadioPayload(Band.values()[(flags & 15) % Band.values().length], (flags & 0x10) != 0, (flags & 0x20) != 0,
                        (flags & 0x40) != 0, (flags & 0x80) != 0, buffer.readByte(), buffer.readByte(), buffer.readByte());
            });

    /** What the client was told last, by band. The threads of the voice chat read it. */
    private static final AtomicReferenceArray<RadioPayload> LATEST = new AtomicReferenceArray<>(Band.values().length);

    public static RadioPayload off(Band band) { return new RadioPayload(band, false, false, false, false, 0, 0, 0); }

    /** Only on the client. */
    public static RadioPayload latest(Band band) {
        RadioPayload latest = LATEST.get(band.ordinal());
        return latest == null ? off(band) : latest;
    }

    public void remember() { LATEST.set(band.ordinal(), this); }

    @Override
    public Type<RadioPayload> type() { return TYPE; }
}
