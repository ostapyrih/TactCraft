package tactcraft.mod.radio;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.SplittableRandom;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import tactcraft.mod.Config;
import tactcraft.mod.TactCraft;
import tactcraft.radio.Antenna;
import tactcraft.radio.Conditions;
import tactcraft.radio.Ether;
import tactcraft.radio.PacketModem;
import tactcraft.radio.PacketModem.Activity;
import tactcraft.radio.PacketModem.Settings;
import tactcraft.radio.Point;
import tactcraft.radio.Site;

/**
 * The {@link Ether} of one dimension and the modems in it. They live on a thread of their own, half a tick or so
 * behind the game, which never waits for them.
 */
public final class Airwaves {
    private static final int STEPS_PER_TICK = (int) (50_000 / PacketModem.STEP);
    /** A radio thread that is further behind than this skips time. */
    private static final int MOST_TICKS_BEHIND = 40;
    private static final int WEATHER_INTERVAL = 100;
    /** Walls this near an antenna count, see Path.NEAR. */
    private static final int NEAR = 33;

    private static final Map<ServerLevel, Airwaves> LEVELS = new HashMap<>();
    /** One thread for all dimensions. It ends when there is nothing to do. */
    private static final ThreadPoolExecutor THREAD = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(), task -> {
        Thread thread = new Thread(task, "TactCraft radio");
        thread.setDaemon(true);
        return thread;
    });

    static {
        THREAD.allowCoreThreadTimeOut(true);
    }

    private final ServerLevel level;
    private final LevelTerrain terrain;
    private final List<Station> stations = new ArrayList<>();
    private final Queue<Runnable> tasks = new ConcurrentLinkedQueue<>();
    private final AtomicInteger ticksToDo = new AtomicInteger();

    // Only the radio thread touches these.
    private final Ether ether;
    private final SplittableRandom random = new SplittableRandom();
    private final List<Station> working = new ArrayList<>();
    private long time;
    private boolean failed;

    private Airwaves(ServerLevel level) {
        this.level = level;
        terrain = new LevelTerrain(level);
        ether = new Ether(terrain, Config.RADIO_SCALE.get(), Config.RADIO_FADING.get(), level.getSeed());
    }

    public static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((LevelEvent.Load event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                of(level);
            }
        });
        bus.addListener((LevelEvent.Unload event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                LEVELS.remove(level);
            }
        });
        bus.addListener((ChunkEvent.Load event) -> {
            if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk) {
                of(level).terrain.loaded(chunk);
            }
        });
        bus.addListener((ChunkEvent.Unload event) -> {
            if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk
                    && LEVELS.containsKey(level)) {
                of(level).terrain.unloaded(chunk);
            }
        });
        bus.addListener((LevelTickEvent.Post event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                of(level).tick();
            }
        });
        bus.addListener((BlockEvent.BreakEvent event) -> blockChanged(event.getLevel(), event.getPos()));
        bus.addListener((BlockEvent.EntityPlaceEvent event) -> blockChanged(event.getLevel(), event.getPos()));
    }

    public static Airwaves of(ServerLevel level) { return LEVELS.computeIfAbsent(level, Airwaves::new); }

    /** Whether a radio already uses this antenna. */
    public static boolean isTaken(Level level, BlockPos antenna) {
        return level instanceof ServerLevel server
                && of(server).stations.stream().anyMatch(s -> s.hasAntenna && s.pos.equals(antenna));
    }

    private static void blockChanged(LevelAccessor where, BlockPos pos) {
        if (where instanceof ServerLevel level && of(level).stations.stream().anyMatch(s -> s.pos.closerThan(pos, NEAR * 1.5))) {
            Airwaves airwaves = of(level);
            int x = pos.getX(), z = pos.getZ();
            // Also asked of players who are then not allowed to; that only costs a new calculation.
            airwaves.tasks.add(() -> airwaves.ether.terrainChanged(
                    airwaves.working.stream().map(s -> s.site).toList(), x, z, x, z));
        }
    }

    /** @param antenna null when the radio has none; it is then at the position of the radio itself */
    public Station open(BlockPos pos, Antenna antenna, double watts, Settings settings, boolean kiss) {
        Station station = new Station(pos.immutable(), antenna != null, settings, kiss);
        stations.add(station);
        tasks.add(() -> {
            station.site = ether.addSite(new Point(pos.getX() + 0.5, pos.getY() + 0.8, pos.getZ() + 0.5));
            station.modem = new PacketModem(ether, station.site, antenna, watts, settings, kiss, random.split());
            working.add(station);
        });
        return station;
    }

    private void tick() {
        if (stations.isEmpty() && tasks.isEmpty()) {
            return;
        }
        if (level.getGameTime() % WEATHER_INTERVAL == 0) {
            double sun = level.dimensionType().hasSkyLight() ? Math.clamp(Math.cos(level.getSunAngle(1)), 0, 1) : 0;
            Conditions conditions = new Conditions(sun, level.isThundering());
            tasks.add(() -> ether.setConditions(conditions));
        }
        if (ticksToDo.get() < MOST_TICKS_BEHIND && ticksToDo.getAndIncrement() == 0) {
            THREAD.execute(this::work);
        }
    }

    private void work() {
        do {
            try {
                workOneTick();
            } catch (RuntimeException e) {
                if (!failed) {
                    failed = true;
                    TactCraft.LOG.error("Radio in {} has a problem; it goes on, and later problems are not reported",
                            level.dimension().location(), e);
                }
            }
        } while (ticksToDo.decrementAndGet() > 0);
    }

    private void workOneTick() {
        for (Runnable task = tasks.poll(); task != null; task = tasks.poll()) {
            task.run();
        }
        for (int i = 0; i < STEPS_PER_TICK; i++) {
            time += PacketModem.STEP;
            ether.advance(time);
            for (Station station : working) {
                station.modem.run();
            }
        }
        working.forEach(Station::publish);
    }

    /** What a block sees of its modem. All methods are for the server thread, except the private ones. */
    public final class Station {
        private final BlockPos pos;
        private final boolean hasAntenna;
        private final Queue<byte[]> output = new ConcurrentLinkedQueue<>();
        private volatile Settings settings;
        private volatile boolean kiss;
        private volatile Activity activity = Activity.IDLE;
        private Site site;
        private PacketModem modem;

        private Station(BlockPos pos, boolean hasAntenna, Settings settings, boolean kiss) {
            this.pos = pos;
            this.hasAntenna = hasAntenna;
            this.settings = settings;
            this.kiss = kiss;
        }

        private void publish() {
            settings = modem.settings();
            kiss = modem.isKiss();
            activity = modem.activity();
            byte[] characters = modem.takeOutput();
            if (characters.length > 0) {
                output.add(characters);
            }
        }

        public Settings settings() { return settings; }

        public boolean isKiss() { return kiss; }

        public Activity activity() { return activity; }

        /** Characters from the computer. */
        public void send(byte[] characters) { tasks.add(() -> modem.receive(characters)); }

        /** The next characters for the computer, or null. */
        public byte[] poll() { return output.poll(); }

        public void close() {
            stations.remove(this);
            tasks.add(() -> {
                modem.remove();
                working.remove(this);
            });
        }
    }
}
