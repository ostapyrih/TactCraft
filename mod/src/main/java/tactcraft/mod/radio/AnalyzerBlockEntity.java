package tactcraft.mod.radio;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import tactcraft.mod.Registry;
import tactcraft.mod.network.RadioPayload;
import tactcraft.mod.network.SpectrumPayload;
import tactcraft.mod.network.StationPayload;
import tactcraft.mod.power.MainsPower;
import tactcraft.mod.radio.Airwaves.Heard;
import tactcraft.mod.radio.Airwaves.Line;
import tactcraft.mod.radio.Airwaves.Scan;
import tactcraft.mod.radio.Airwaves.Tap;
import tactcraft.mod.walkie.Band;
import tactcraft.mod.walkie.Walkies;
import tactcraft.radio.Antenna;

/** Shows the power on every frequency of a range. It measures only while somebody is near or a computer is connected. */
public final class AnalyzerBlockEntity extends RadioDeviceBlockEntity {
    public static final double MIN_MHZ = 1, MAX_MHZ = 1000, MIN_SPAN = 0.1, MAX_SPAN = 200;
    private static final int WATCH_DISTANCE = 16;
    /** The short rod that comes with it. */
    private static final double ROD_DB = -10;
    private static final int PRINTED = 20;
    private static final int VOLUME = 7;
    private static final double SQUELCH_DB = 6;
    private static final String HELP = """
            FREQ mhz   middle of the range
            SPAN mhz   its width
            SCAN       the range in 20 steps, MHz and dBm
            PEAK       the strongest signal
            LISTEN mhz plays what is said there: AM below 30 MHz, FM above. LISTEN OFF""".replace("\n", "\r\n");

    private final DeviceConsole console = new DeviceConsole(this::command);
    private double middle = 145, span = 2;
    private Scan scan;
    private Line shown;
    /** What its loudspeaker plays, MHz, or 0. */
    private double listening;
    private RadioPayload last;
    private Tap tap;
    private RadioPayload sound = RadioPayload.off(Band.VHF);
    private final Set<UUID> told = new HashSet<>();

    public AnalyzerBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.ANALYZER_ENTITY.get(), pos, state, new MainsPower.Inlet(3, 2.5, 14.5), new Vec3(11, 2.5, 14.5), new Vec3(6.5, 2.5, 14.5));
    }

    @Override
    protected double demand() { return !isSwitchedOn() ? 0 : scan == null ? 5 : 45; }

    private boolean isSwitchedOn() { return getBlockState().getValue(AnalyzerBlock.ON); }

    /** The latest line, or null while it does not measure. */
    public Line line() { return shown; }

    public void tune(double middle, double span) {
        if (Double.isFinite(middle) && Double.isFinite(span)) {
            this.span = Math.clamp(span, MIN_SPAN, MAX_SPAN);
            this.middle = Math.clamp(middle, MIN_MHZ + this.span / 2, MAX_MHZ - this.span / 2);
            setChanged();
            look();
        }
    }

    /** @param mhz 0 for silence */
    public void listen(double mhz) {
        double next = mhz >= MIN_MHZ && mhz <= MAX_MHZ ? mhz : 0;
        if (next != listening) {
            listening = next;
            closeTap();
            setChanged();
        }
    }

    /** What its loudspeaker does. */
    public RadioPayload sound() { return sound; }

    private void closeTap() {
        if (tap != null) {
            tap.close();
            tap = null;
        }
    }

    private void play() {
        if (scan == null || listening == 0) {
            sound = RadioPayload.off(Band.VHF);
        } else {
            if (tap == null) {
                Mount mount = mount(0);
                tap = Airwaves.of((ServerLevel) level).openTap(point(mount), mount == null ? Antenna.whip(ROD_DB, listening) : mount.antenna(listening), listening);
            }
            Heard heard = tap.heard();
            boolean open = heard.aboveNoise() > SQUELCH_DB;
            // The band only says how it sounds: AM or FM.
            sound = new RadioPayload(listening < 30 ? Band.CB : Band.VHF, true, false, open, open && heard.tones(), open ? (int) Math.round(heard.quality() * 20) * 5 : 0,
                    Walkies.meter(heard), VOLUME);
        }
        UUID speaker = sound.open() && sound.quality() > 0 ? tap.heard().speaker() : null;
        for (Player player : level.players()) {
            boolean near = sound.on() && isWatching(player);
            if (near && speaker != null && !speaker.equals(player.getUUID())) {
                Walkies.play(speaker, new Walkies.Listener(player.getUUID(), sound.band(), worldPosition));
            }
            boolean before = near ? !told.add(player.getUUID()) : told.remove(player.getUUID());
            if (near && (!before || !sound.equals(last)) || !near && before) {
                sendSound(player, near ? sound : RadioPayload.off(sound.band()));
            }
        }
        last = sound;
    }

    private void sendSound(Player player, RadioPayload state) {
        if (player instanceof ServerPlayer receiver && receiver.connection.hasChannel(StationPayload.TYPE)) {
            PacketDistributor.sendToPlayer(receiver, new StationPayload(worldPosition, state));
        }
    }

    @Override
    public void setRemoved() {
        if (!level.isClientSide) {
            level.players().stream().filter(p -> told.contains(p.getUUID())).forEach(p -> sendSound(p, RadioPayload.off(sound.band())));
            told.clear();
        }
        super.setRemoved();
    }

    private void look() {
        if (scan != null) {
            Mount mount = mount(0);
            scan.look(mount == null ? Antenna.whip(ROD_DB, middle) : mount.antenna(middle), middle - span / 2, middle + span / 2);
        }
    }

    private boolean isWatching(Player player) { return player.position().closerThan(Vec3.atCenterOf(worldPosition), WATCH_DISTANCE); }

    @Override
    protected void serverTick() {
        super.serverTick();
        boolean needed = cable(0) != null || level.players().stream().anyMatch(this::isWatching);
        if (!needed || !isWorking()) {
            close();
        } else if (scan == null && isReady()) {
            Mount mount = mount(0);
            scan = Airwaves.of((ServerLevel) level).openScan(point(mount));
            look();
        }
        Line line = scan == null ? null : scan.line();
        if (line != null && line != shown) {
            SpectrumPayload payload = SpectrumPayload.of(worldPosition, line, listening);
            for (Player player : level.players()) {
                if (isWatching(player) && player instanceof ServerPlayer receiver && receiver.connection.hasChannel(SpectrumPayload.TYPE)) {
                    PacketDistributor.sendToPlayer(receiver, payload);
                }
            }
        }
        shown = line;
        play();
    }

    @Override
    protected void close() {
        closeTap();
        if (scan != null) {
            scan.close();
            scan = null;
        }
        shown = null;
    }

    @Override
    protected boolean isWorking() { return isSwitchedOn() && mains().isPresent(); }

    @Override
    protected void receive(byte[] characters) { send(console.receive(characters)); }

    private static double mhz(Line line, int step) { return line.from() + (line.to() - line.from()) * (step + 0.5) / Scan.STEPS; }

    private static String print(double mhz, double dbm) { return String.format(Locale.ROOT, "%.4f %.1f", mhz, dbm); }

    private String command(String[] words) {
        double value = DeviceConsole.number(words, 1);
        switch (words[0]) {
            case "HELP", "?" -> { return HELP; }
            case "FREQ", "SPAN" -> {
                boolean freq = words[0].equals("FREQ");
                if (!(value >= (freq ? MIN_MHZ : MIN_SPAN) && value <= (freq ? MAX_MHZ : MAX_SPAN))) {
                    return freq ? "? 1 to 1000 MHz" : "? 0.1 to 200 MHz";
                }
                tune(freq ? value : middle, freq ? span : value);
                return String.format(Locale.ROOT, "%.3f TO %.3f MHZ", middle - span / 2, middle + span / 2);
            }
            case "LISTEN" -> {
                boolean off = words.length == 2 && words[1].equals("OFF");
                if (!off && !(value >= MIN_MHZ && value <= MAX_MHZ)) {
                    return "? 1 to 1000 MHz, or OFF";
                }
                listen(off ? 0 : value);
                return off ? "SILENT" : String.format(Locale.ROOT, "%.4f MHZ", value);
            }
            case "SCAN", "PEAK" -> {
                Line line = shown;
                if (line == null) {
                    return "? NOT READY";
                }
                StringBuilder out = new StringBuilder();
                int group = words[0].equals("PEAK") ? Scan.STEPS : Scan.STEPS / PRINTED;
                for (int i = 0; i < Scan.STEPS; i += group) {
                    int best = i;
                    for (int k = i; k < i + group; k++) {
                        best = line.dbm()[k] > line.dbm()[best] ? k : best;
                    }
                    out.append(i == 0 ? "" : "\r\n").append(print(mhz(line, best), line.dbm()[best]));
                }
                return out.toString();
            }
            default -> { return null; }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putDouble("middle", middle);
        tag.putDouble("span", span);
        tag.putDouble("listening", listening);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        listening = tag.getDouble("listening");
        if (tag.contains("span")) {
            span = Math.clamp(tag.getDouble("span"), MIN_SPAN, MAX_SPAN);
            middle = Math.clamp(tag.getDouble("middle"), MIN_MHZ, MAX_MHZ);
        }
    }
}
