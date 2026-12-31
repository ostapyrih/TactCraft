package tactcraft.mod.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import tactcraft.mod.TactCraft;

/**
 * The game on a console. The computers of the players compute it: the server only says which buttons are down in each tick,
 * so everybody has the same picture. The server never runs a game.
 */
public final class ConsolePayloads {
    /** What a client may send at once is limited by Minecraft. */
    private static final int MAX_STATE = 32_000, MAX_TICKS = 3 * 4096, MAX_ROM = 800 * 1024;
    /** Each tick is three bytes: both gamepads, and whether the reset button was pressed. */
    public static final int TICK_BYTES = 3;

    private ConsolePayloads() { }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
        return new CustomPacketPayload.Type<>(TactCraft.id("console_" + name));
    }

    /**
     * Somebody begins to look.
     *
     * @param cartridge see {@link tactcraft.mod.console.Cartridges}
     * @param session differs for each time a game starts
     * @param tick when the state was
     * @param state packed; empty when it is a fresh start
     * @param battery packed memory of the cartridge for a fresh start, or empty
     * @param ticks what happened since
     */
    public record Start(BlockPos pos, String cartridge, long romId, int session, int tick, byte[] state, byte[] battery, byte[] ticks) implements CustomPacketPayload {
        public static final Type<Start> TYPE = ConsolePayloads.type("start");
        public static final StreamCodec<RegistryFriendlyByteBuf, Start> CODEC = StreamCodec.ofMember(Start::write, in -> new Start(in.readBlockPos(),
                in.readUtf(256), in.readLong(), in.readInt(), in.readVarInt(), in.readByteArray(MAX_STATE), in.readByteArray(MAX_STATE), in.readByteArray(MAX_TICKS)));

        private void write(RegistryFriendlyByteBuf out) {
            out.writeBlockPos(pos);
            out.writeUtf(cartridge, 256);
            out.writeLong(romId);
            out.writeInt(session);
            out.writeVarInt(tick);
            out.writeByteArray(state);
            out.writeByteArray(battery);
            out.writeByteArray(ticks);
        }

        @Override
        public Type<Start> type() { return TYPE; }
    }

    /** @param ask whether this client shall send the state after this tick */
    public record Tick(BlockPos pos, byte first, byte second, boolean reset, boolean ask) implements CustomPacketPayload {
        public static final Type<Tick> TYPE = ConsolePayloads.type("tick");
        public static final StreamCodec<RegistryFriendlyByteBuf, Tick> CODEC = StreamCodec.ofMember(Tick::write, Tick::read);

        private static Tick read(RegistryFriendlyByteBuf in) {
            BlockPos pos = in.readBlockPos();
            byte first = in.readByte(), second = in.readByte(), flags = in.readByte();
            return new Tick(pos, first, second, (flags & 1) != 0, (flags & 2) != 0);
        }

        private void write(RegistryFriendlyByteBuf out) {
            out.writeBlockPos(pos);
            out.writeByte(first);
            out.writeByte(second);
            out.writeByte((reset ? 1 : 0) | (ask ? 2 : 0));
        }

        @Override
        public Type<Tick> type() { return TYPE; }
    }

    /** The game is over, or this player is too far away. @param ask whether this client shall send the last state */
    public record Stop(BlockPos pos, boolean ask) implements CustomPacketPayload {
        public static final Type<Stop> TYPE = ConsolePayloads.type("stop");
        public static final StreamCodec<RegistryFriendlyByteBuf, Stop> CODEC = StreamCodec.ofMember((stop, out) -> {
            out.writeBlockPos(stop.pos);
            out.writeBoolean(stop.ask);
        }, in -> new Stop(in.readBlockPos(), in.readBoolean()));

        @Override
        public Type<Stop> type() { return TYPE; }
    }

    /** From a client that was asked. */
    public record State(BlockPos pos, int session, int tick, byte[] state) implements CustomPacketPayload {
        public static final Type<State> TYPE = ConsolePayloads.type("state");
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.ofMember((state, out) -> {
            out.writeBlockPos(state.pos);
            out.writeInt(state.session);
            out.writeVarInt(state.tick);
            out.writeByteArray(state.state);
        }, in -> new State(in.readBlockPos(), in.readInt(), in.readVarInt(), in.readByteArray(MAX_STATE)));

        public static boolean fits(byte[] state) { return state.length <= MAX_STATE; }

        @Override
        public Type<State> type() { return TYPE; }
    }

    /** To the server: a cartridge that is not one of the mod. From the server: what is on it. */
    public record RomFile(BlockPos pos, long romId, byte[] file) implements CustomPacketPayload {
        public static final Type<RomFile> TYPE = ConsolePayloads.type("rom");
        public static final StreamCodec<RegistryFriendlyByteBuf, RomFile> CODEC = StreamCodec.ofMember((rom, out) -> {
            out.writeBlockPos(rom.pos);
            out.writeLong(rom.romId);
            out.writeByteArray(rom.file);
        }, in -> new RomFile(in.readBlockPos(), in.readLong(), in.readByteArray(MAX_ROM)));

        @Override
        public Type<RomFile> type() { return TYPE; }
    }

    /** To a client: a gamepad is in this player's hands. */
    public record Play(BlockPos pos, byte gamepad) implements CustomPacketPayload {
        public static final Type<Play> TYPE = ConsolePayloads.type("play");
        public static final StreamCodec<RegistryFriendlyByteBuf, Play> CODEC = StreamCodec.ofMember((play, out) -> {
            out.writeBlockPos(play.pos);
            out.writeByte(play.gamepad);
        }, in -> new Play(in.readBlockPos(), in.readByte()));

        @Override
        public Type<Play> type() { return TYPE; }
    }

    /** From the client that has it. @param held false when the player puts it down */
    public record Buttons(BlockPos pos, byte buttons, boolean held) implements CustomPacketPayload {
        public static final Type<Buttons> TYPE = ConsolePayloads.type("buttons");
        public static final StreamCodec<RegistryFriendlyByteBuf, Buttons> CODEC = StreamCodec.ofMember((pad, out) -> {
            out.writeBlockPos(pad.pos);
            out.writeByte(pad.buttons);
            out.writeBoolean(pad.held);
        }, in -> new Buttons(in.readBlockPos(), in.readByte(), in.readBoolean()));

        @Override
        public Type<Buttons> type() { return TYPE; }
    }
}
