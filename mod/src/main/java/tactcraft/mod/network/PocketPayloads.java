package tactcraft.mod.network;

import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import tactcraft.mod.TactCraft;

/**
 * The game in a pocket console. The computer of its player computes it alone. With a cable the computers of both players
 * compute both consoles, and the server tells them which buttons are down in each tick.
 */
public final class PocketPayloads {
    /** What a client may send at once is limited by Minecraft, so a state comes in parts. */
    public static final int PART = 30_000;
    private static final int MAX_STATE = 100_000, MAX_ROM = 1 << 20;

    private PocketPayloads() { }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
        return new CustomPacketPayload.Type<>(TactCraft.id("pocket_" + name));
    }

    /**
     * To the client: play.
     *
     * @param coloured whether it is the console with colours
     * @param cartridge see {@link tactcraft.mod.console.Cartridges}
     * @param state packed, from the last time; empty when it has just been switched on
     * @param battery packed memory of the cartridge, or empty
     */
    public record Open(UUID device, boolean coloured, String cartridge, long romId, byte[] state, byte[] battery) implements CustomPacketPayload {
        public static final Type<Open> TYPE = PocketPayloads.type("open");
        public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = StreamCodec.ofMember((open, out) -> {
            UUIDUtil.STREAM_CODEC.encode(out, open.device);
            out.writeBoolean(open.coloured);
            out.writeUtf(open.cartridge, 256);
            out.writeLong(open.romId);
            out.writeByteArray(open.state);
            out.writeByteArray(open.battery);
        }, in -> new Open(UUIDUtil.STREAM_CODEC.decode(in), in.readBoolean(), in.readUtf(256), in.readLong(), in.readByteArray(MAX_STATE), in.readByteArray(MAX_STATE)));

        @Override
        public Type<Open> type() { return TYPE; }
    }

    /** Go on alone, stop and send the state because there is a cable, or put it away. */
    public enum Mode { ALONE, HOLD, CLOSE }

    public record Change(Mode mode) implements CustomPacketPayload {
        public static final Type<Change> TYPE = PocketPayloads.type("change");
        public static final StreamCodec<RegistryFriendlyByteBuf, Change> CODEC =
                StreamCodec.ofMember((change, out) -> out.writeEnum(change.mode), in -> new Change(in.readEnum(Mode.class)));

        @Override
        public Type<Change> type() { return TYPE; }
    }

    /** Both are there: from these states on. @param second whether the console of this player is the second one */
    public record Pair(boolean second, String otherCartridge, long otherRomId, byte[] firstState, byte[] secondState) implements CustomPacketPayload {
        public static final Type<Pair> TYPE = PocketPayloads.type("pair");
        public static final StreamCodec<RegistryFriendlyByteBuf, Pair> CODEC = StreamCodec.ofMember((pair, out) -> {
            out.writeBoolean(pair.second);
            out.writeUtf(pair.otherCartridge, 256);
            out.writeLong(pair.otherRomId);
            out.writeByteArray(pair.firstState);
            out.writeByteArray(pair.secondState);
        }, in -> new Pair(in.readBoolean(), in.readUtf(256), in.readLong(), in.readByteArray(MAX_STATE), in.readByteArray(MAX_STATE)));

        @Override
        public Type<Pair> type() { return TYPE; }
    }

    public record Tick(byte first, byte second) implements CustomPacketPayload {
        public static final Type<Tick> TYPE = PocketPayloads.type("tick");
        public static final StreamCodec<RegistryFriendlyByteBuf, Tick> CODEC = StreamCodec.ofMember((tick, out) -> {
            out.writeByte(tick.first);
            out.writeByte(tick.second);
        }, in -> new Tick(in.readByte(), in.readByte()));

        @Override
        public Type<Tick> type() { return TYPE; }
    }

    /** Why a state comes: now and then, because of {@link Mode#HOLD}, or because the player puts the console away. */
    public enum Reason { KEEP, HELD, CLOSED }

    /** From the client: a part of the packed state. */
    public record Save(Reason reason, boolean last, byte[] part) implements CustomPacketPayload {
        public static final Type<Save> TYPE = PocketPayloads.type("save");
        public static final StreamCodec<RegistryFriendlyByteBuf, Save> CODEC = StreamCodec.ofMember((save, out) -> {
            out.writeEnum(save.reason);
            out.writeBoolean(save.last);
            out.writeByteArray(save.part);
        }, in -> new Save(in.readEnum(Reason.class), in.readBoolean(), in.readByteArray(PART)));

        @Override
        public Type<Save> type() { return TYPE; }
    }

    /** From the client: all buttons that are down now. */
    public record Buttons(byte buttons) implements CustomPacketPayload {
        public static final Type<Buttons> TYPE = PocketPayloads.type("buttons");
        public static final StreamCodec<RegistryFriendlyByteBuf, Buttons> CODEC =
                StreamCodec.ofMember((buttons, out) -> out.writeByte(buttons.buttons), in -> new Buttons(in.readByte()));

        @Override
        public Type<Buttons> type() { return TYPE; }
    }

    public enum Action { OFF, EJECT, UNPLUG }

    public record Press(UUID device, Action action) implements CustomPacketPayload {
        public static final Type<Press> TYPE = PocketPayloads.type("press");
        public static final StreamCodec<RegistryFriendlyByteBuf, Press> CODEC = StreamCodec.ofMember((press, out) -> {
            UUIDUtil.STREAM_CODEC.encode(out, press.device);
            out.writeEnum(press.action);
        }, in -> new Press(UUIDUtil.STREAM_CODEC.decode(in), in.readEnum(Action.class)));

        @Override
        public Type<Press> type() { return TYPE; }
    }

    /** To the server: a cartridge that is not one of the mod. From the server: what is on it. */
    public record RomFile(long romId, byte[] file) implements CustomPacketPayload {
        public static final Type<RomFile> TYPE = PocketPayloads.type("rom");
        public static final StreamCodec<RegistryFriendlyByteBuf, RomFile> CODEC = StreamCodec.ofMember((rom, out) -> {
            out.writeLong(rom.romId);
            out.writeByteArray(rom.file);
        }, in -> new RomFile(in.readLong(), in.readByteArray(MAX_ROM)));

        @Override
        public Type<RomFile> type() { return TYPE; }
    }

    /** To everybody near: these two players have a cable between them. Again every second, or it is gone. */
    public record Cable(int first, int second) implements CustomPacketPayload {
        public static final Type<Cable> TYPE = PocketPayloads.type("cable");
        public static final StreamCodec<RegistryFriendlyByteBuf, Cable> CODEC = StreamCodec.ofMember((cable, out) -> {
            out.writeVarInt(cable.first);
            out.writeVarInt(cable.second);
        }, in -> new Cable(in.readVarInt(), in.readVarInt()));

        @Override
        public Type<Cable> type() { return TYPE; }
    }
}
