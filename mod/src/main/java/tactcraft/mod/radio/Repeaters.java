package tactcraft.mod.radio;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import tactcraft.mod.Registry;
import tactcraft.mod.radio.Airwaves.Heard;
import tactcraft.mod.walkie.Band;

/**
 * The repeaters of one dimension. They stand on hills where nobody is, so they work without their chunk: it was
 * looked at while it was loaded, and what was true then, power included, counts until it is loaded again.
 */
public final class Repeaters extends SavedData {
    private static final Factory<Repeaters> FACTORY = new Factory<>(Repeaters::new, Repeaters::load);
    private static final Codec<List<Repeater>> CODEC = Repeater.CODEC.listOf();
    private static final int CHECK_INTERVAL = 20;

    private final Map<BlockPos, Repeater> repeaters = new HashMap<>();

    public static void register() {
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                of(level).tick(level);
            }
        });
    }

    public static Repeaters of(ServerLevel level) { return level.getDataStorage().computeIfAbsent(FACTORY, "tactcraft_repeaters"); }

    /** The repeater on this block; a new one when there was none. */
    public Repeater at(BlockPos pos) {
        return repeaters.computeIfAbsent(pos.immutable(), p -> {
            setDirty();
            return new Repeater(p, new Settings(true, Band.VHF, 64, 2, 180), Optional.empty(), Optional.empty(), false);
        });
    }

    void remove(BlockPos pos) {
        Repeater repeater = repeaters.remove(pos);
        if (repeater != null) {
            repeater.close();
            setDirty();
        }
    }

    private void tick(ServerLevel level) {
        if (repeaters.isEmpty()) {
            return;
        }
        if (level.getGameTime() % CHECK_INTERVAL == 0) {
            for (BlockPos pos : List.copyOf(repeaters.keySet())) {
                if (level.isLoaded(pos) && !level.getBlockState(pos).is(Registry.REPEATER.get())) {
                    remove(pos);
                }
            }
        }
        repeaters.values().forEach(repeater -> repeater.tick(level));
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CODEC.encodeStart(NbtOps.INSTANCE, new ArrayList<>(repeaters.values())).ifSuccess(list -> tag.put("repeaters", list));
        return tag;
    }

    private static Repeaters load(CompoundTag tag, HolderLookup.Provider registries) {
        Repeaters result = new Repeaters();
        CODEC.parse(NbtOps.INSTANCE, tag.get("repeaters")).result().ifPresent(list -> list.forEach(r -> result.repeaters.put(r.pos, r)));
        return result;
    }

    /**
     * @param channel the one it sends on, counted from 0
     * @param squelch 1 to 9
     * @param timeout longest transmission, seconds
     */
    public record Settings(boolean on, Band band, int channel, int squelch, int timeout) {
        static final Codec<Settings> CODEC = RecordCodecBuilder.<Settings>create(i -> i.group(
                Codec.BOOL.fieldOf("on").forGetter(Settings::on),
                Codec.BOOL.xmap(uhf -> uhf ? Band.UHF : Band.VHF, band -> band == Band.UHF).fieldOf("uhf").forGetter(Settings::band),
                Codec.INT.fieldOf("channel").forGetter(Settings::channel),
                Codec.INT.fieldOf("squelch").forGetter(Settings::squelch),
                Codec.INT.fieldOf("timeout").forGetter(Settings::timeout)).apply(i, Settings::new))
                .validate(s -> s.band.canRepeat(s.channel) ? DataResult.success(s)
                        : DataResult.error(() -> "channel " + s.channel));
    }

    /** Listens on one frequency and sends what it hears on another. */
    public static final class Repeater {
        private static final Codec<Repeater> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(r -> r.pos), Settings.CODEC.fieldOf("settings").forGetter(r -> r.settings),
                Mount.CODEC.optionalFieldOf("input").forGetter(r -> r.input), Mount.CODEC.optionalFieldOf("output").forGetter(r -> r.output),
                Codec.BOOL.fieldOf("powered").forGetter(r -> r.powered)).apply(i, Repeater::new));
        static final double WATTS = 25;
        /** It stays on the air this long after a transmission, so that short gaps do not chop it. */
        private static final int HANG_TICKS = 15;
        private static final double SQUELCH_DB = 4;

        private final BlockPos pos;
        private Settings settings;
        private Optional<Mount> input, output;
        private boolean powered;
        private Airwaves.VoiceSet receiver, transmitter;
        private int hang, busy;
        private double level;

        private Repeater(BlockPos pos, Settings settings, Optional<Mount> input, Optional<Mount> output, boolean powered) {
            this.pos = pos;
            this.settings = settings;
            this.input = input;
            this.output = output;
            this.powered = powered;
        }

        public Settings settings() { return settings; }

        Optional<Mount> input() { return input; }

        Optional<Mount> output() { return output; }

        boolean isPowered() { return powered; }

        public boolean isWorking() { return receiver != null; }

        public boolean isSending() { return transmitter != null && transmitter.isKeyed(); }

        /** Signal on the input above the noise, dB. */
        public double signal() { return level; }

        /** Returns whether anything changed. */
        boolean set(Settings next, Optional<Mount> in, Optional<Mount> out, boolean power) {
            if (next.equals(settings) && in.equals(input) && out.equals(output) && power == powered) {
                return false;
            }
            settings = next;
            input = in;
            output = out;
            powered = power;
            close();
            return true;
        }

        private void open(ServerLevel world) {
            Band band = settings.band;
            double out = band.mhz(settings.channel), in = band.inputMhz(settings.channel);
            Airwaves air = Airwaves.of(world);
            receiver = air.openVoice(input.orElseThrow().point(), input.orElseThrow().antenna(in), band.mode(), in, in, 1);
            transmitter = air.openVoice(output.orElseThrow().point(), output.orElseThrow().antenna(out), band.mode(), out, out, WATTS);
            receiver.keepOut(transmitter);
        }

        private void tick(ServerLevel world) {
            if (!settings.on || !powered || input.isEmpty() || output.isEmpty()) {
                close();
                return;
            }
            if (receiver == null) {
                open(world);
            }
            Heard heard = receiver.heard();
            level = heard.aboveNoise();
            boolean carrier = level >= settings.squelch * SQUELCH_DB;
            busy = carrier ? busy + 1 : 0;
            hang = carrier ? HANG_TICKS : Math.max(0, hang - 1);
            UUID speaker = carrier ? heard.speaker() : null;
            transmitter.say(speaker, carrier ? heard.quality() : 1);
            transmitter.key(hang > 0 && busy <= settings.timeout * 20);
        }

        private void close() {
            if (receiver != null) {
                receiver.close();
                transmitter.close();
                receiver = transmitter = null;
            }
            hang = busy = 0;
            level = 0;
        }
    }
}
