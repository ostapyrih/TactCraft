package tactcraft.mod.radio;

import java.util.Locale;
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
import tactcraft.mod.network.SpectrumPayload;
import tactcraft.mod.power.MainsPower;
import tactcraft.mod.radio.Airwaves.Line;
import tactcraft.mod.radio.Airwaves.Scan;
import tactcraft.radio.Antenna;

/** Shows the power on every frequency of a range. It measures only while somebody is near or a computer is connected. */
public final class AnalyzerBlockEntity extends RadioDeviceBlockEntity {
    public static final double MIN_MHZ = 1, MAX_MHZ = 1000, MIN_SPAN = 0.1, MAX_SPAN = 200;
    private static final int WATCH_DISTANCE = 16;
    /** The short rod that comes with it. */
    private static final double ROD_DB = -10;
    private static final int PRINTED = 20;
    private static final String HELP = """
            FREQ mhz   middle of the range
            SPAN mhz   its width
            SCAN       the range in 20 steps, MHz and dBm
            PEAK       the strongest signal""".replace("\n", "\r\n");

    private final DeviceConsole console = new DeviceConsole(this::command);
    private double middle = 145, span = 2;
    private Scan scan;
    private Line shown;

    public AnalyzerBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.ANALYZER_ENTITY.get(), pos, state, new MainsPower.Inlet(3, 2.5, 14.5), new Vec3(11, 2.5, 14.5), new Vec3(6.5, 2.5, 14.5));
    }

    @Override
    protected double demand() { return scan == null ? 5 : 45; }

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
        if (!needed || !mains().isPresent()) {
            close();
        } else if (scan == null && isReady()) {
            Mount mount = mount(0);
            scan = Airwaves.of((ServerLevel) level).openScan(point(mount));
            look();
        }
        Line line = scan == null ? null : scan.line();
        if (line != null && line != shown) {
            SpectrumPayload payload = SpectrumPayload.of(worldPosition, line);
            for (Player player : level.players()) {
                if (isWatching(player) && player instanceof ServerPlayer receiver && receiver.connection.hasChannel(SpectrumPayload.TYPE)) {
                    PacketDistributor.sendToPlayer(receiver, payload);
                }
            }
        }
        shown = line;
    }

    @Override
    protected void close() {
        if (scan != null) {
            scan.close();
            scan = null;
        }
        shown = null;
    }

    @Override
    protected boolean isWorking() { return mains().isPresent(); }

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
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("span")) {
            span = Math.clamp(tag.getDouble("span"), MIN_SPAN, MAX_SPAN);
            middle = Math.clamp(tag.getDouble("middle"), MIN_MHZ, MAX_MHZ);
        }
    }
}
