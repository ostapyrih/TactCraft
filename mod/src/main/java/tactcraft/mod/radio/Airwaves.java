package tactcraft.mod.radio;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import tactcraft.emulator.EthernetFrame;
import tactcraft.mod.Config;
import tactcraft.mod.TactCraft;
import tactcraft.radio.Antenna;
import tactcraft.radio.Conditions;
import tactcraft.radio.Decibels;
import tactcraft.radio.Ether;
import tactcraft.radio.PacketModem;
import tactcraft.radio.PacketModem.Activity;
import tactcraft.radio.PacketModem.Settings;
import tactcraft.radio.Mode;
import tactcraft.radio.Point;
import tactcraft.radio.Receiver;
import tactcraft.radio.Reception;
import tactcraft.radio.Site;
import tactcraft.radio.Transmission;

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
    private static final double NOISE_FIGURE_DB = 7;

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
    private final List<Placed> placed = new ArrayList<>();
    final Queue<Runnable> tasks = new ConcurrentLinkedQueue<>();
    private final AtomicInteger ticksToDo = new AtomicInteger();

    // Only the radio thread touches these.
    final Ether ether;
    private final SplittableRandom random = new SplittableRandom();
    private final List<Station> working = new ArrayList<>();
    private final List<Placed> workingPlaced = new ArrayList<>();
    /** Those of the towers. */
    final List<CellSet> cells = new ArrayList<>();
    private final List<RadioCard> cards = new ArrayList<>();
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

    private static void blockChanged(LevelAccessor where, BlockPos pos) {
        if (!(where instanceof ServerLevel level)) {
            return;
        }
        Airwaves airwaves = of(level);
        if (airwaves.stations.stream().anyMatch(s -> s.pos.closerThan(pos, NEAR * 1.5))
                || airwaves.placed.stream().anyMatch(v -> v.isNear(pos))) {
            int x = pos.getX(), z = pos.getZ();
            // Also asked of players who are then not allowed to; that only costs a new calculation.
            airwaves.tasks.add(() -> airwaves.ether.terrainChanged(
                    Stream.concat(airwaves.working.stream().map(s -> s.site), airwaves.workingPlaced.stream().map(v -> v.site)).toList(),
                    x, z, x, z));
        }
    }

    /** Where the feed of an antenna on this block is. */
    public static Point point(BlockPos pos) { return new Point(pos.getX() + 0.5, pos.getY() + 0.8, pos.getZ() + 0.5); }

    /** @param antenna null when the radio has none; it is then at the position of the radio itself */
    public Station open(BlockPos pos, Antenna antenna, double watts, Settings settings, boolean kiss) {
        Station station = new Station(pos.immutable(), antenna != null, settings, kiss);
        stations.add(station);
        tasks.add(() -> {
            station.site = ether.addSite(point(pos));
            station.modem = new PacketModem(ether, station.site, antenna, watts, settings, kiss, random.split());
            working.add(station);
        });
        return station;
    }

    /** Opens a radio for speech. It listens on one frequency and talks on another, or on the same. */
    public VoiceSet openVoice(Point at, Antenna antenna, Mode mode, double mhz, double talkMhz, double watts) {
        return open(new VoiceSet(at, antenna, mode, mhz, talkMhz, watts, false));
    }

    /** Opens a transmitter that never stops and says nothing. */
    public VoiceSet openJammer(Point at, Antenna antenna, Mode mode, double mhz, double watts) {
        return open(new VoiceSet(at, antenna, mode, mhz, mhz, watts, true));
    }

    public Scan openScan(Point at) { return open(new Scan(at)); }

    /** Opens a receiver that demodulates whatever is on a frequency: radios as well as telephones of the first generation. */
    public Tap openTap(Point at, Antenna antenna, double mhz) { return open(new Tap(at, antenna, mhz)); }

    <T extends Placed> T open(T device) {
        placed.add(device);
        tasks.add(() -> {
            device.site = ether.addSite(device.position);
            device.start();
            workingPlaced.add(device);
        });
        return device;
    }

    /** A sector of a tower. */
    public CellSet openCell(Point at, Antenna antenna, boolean gsm, int channel, int carriers, double watts, Object owner) {
        return open(new CellSet(this, at, antenna, gsm, channel, carriers, watts, owner));
    }

    /** @param gsm which cells it understands, or null for all */
    public MobileSet openMobile(Point at, Antenna antenna, Boolean gsm, double watts) {
        return open(new MobileSet(this, at, antenna, gsm, watts));
    }

    /** Watches a radio link between two dishes. */
    public DishLink openLink(Point from, Point to) { return open(new DishLink(this, from, to)); }

    /** Opens a wireless network card. */
    /** @param mount its antenna, or null for the little one on the card itself */
    public RadioCard openCard(Point at, Mount mount) {
        return open(mount == null ? new RadioCard(at, RadioCard.OWN_ANTENNA) : new RadioCard(mount.point(), mount.antenna(RadioCard.MHZ)));
    }

    /** Waits until the radio thread has done everything so far. Only for tests, whose ticks have no pauses. */
    public static void awaitWork() { java.util.concurrent.CompletableFuture.runAsync(() -> { }, THREAD).join(); }

    private void tick() {
        if (stations.isEmpty() && placed.isEmpty() && tasks.isEmpty()) {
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
            for (long end = time + PacketModem.STEP; time < end; ) {
                // Wireless cards need finer steps, but only while they have something to say.
                time = cards.stream().anyMatch(RadioCard::isBusy) ? time + RadioCard.STEP : end;
                ether.advance(time);
                cards.forEach(RadioCard::run);
            }
            for (Station station : working) {
                station.modem.run();
            }
        }
        working.forEach(Station::publish);
        workingPlaced.forEach(Placed::work);
    }

    /** Something other than a modem that has an antenna. The public methods are for the server thread. */
    abstract class Placed {
        Point position;
        /** Only the radio thread touches it. */
        Site site;

        Placed(Point position) { this.position = position; }

        private boolean isNear(BlockPos pos) {
            return Math.hypot(position.x() - pos.getX(), position.z() - pos.getZ()) < NEAR * 1.5;
        }

        abstract void start();

        /** Once per tick. */
        abstract void work();

        abstract void end();

        public void move(Point to) {
            if (Math.abs(to.x() - position.x()) + Math.abs(to.y() - position.y()) + Math.abs(to.z() - position.z()) > 0.5) {
                position = to;
                tasks.add(() -> site.moveTo(to));
            }
        }

        public void close() {
            placed.remove(this);
            tasks.add(() -> {
                end();
                workingPlaced.remove(this);
            });
        }
    }

    /** What a transmitter for speech carries. It changes while it is on the air. */
    private static final class Speech {
        private volatile UUID speaker;
        private volatile double quality;
        private volatile boolean tones;
    }

    /** What comes out of the loudspeaker of a receiver for speech, whatever is on the air. Only for the radio thread. */
    private Heard hear(Receiver receiver) {
        double above = ether.level(receiver) - ether.emptyLevel(receiver);
        Reception reception = above < 0.1 ? null : ether.listen(receiver);
        if (reception == null || reception.sound() == null || reception.sound() == Mode.Sound.NOISE) {
            return new Heard(null, false, 0, above);
        }
        double quality = reception.voiceQuality(receiver.mode());
        if (reception.sound() == Mode.Sound.TONES) {
            return new Heard(null, true, quality, above);
        }
        Object content = reception.strongest().content();
        if (content instanceof Speech s) {
            return new Heard(s.speaker, s.tones, quality * s.quality, above);
        }
        UUID speaker = switch (content) {
            case MobileSet mobile -> mobile.speaker();
            case CellSet cell -> cell.speaker(receiver.mhz());
            case null, default -> null;
        };
        return new Heard(speaker, false, speaker == null ? 0 : quality, above);
    }

    /**
     * What a voice set hears at one moment.
     *
     * @param speaker whose voice it is, or null
     * @param tones whether the tones of a packet are heard instead of a voice
     * @param quality of the sound, 0 to 1; without a speaker or tones, how silent the carrier is
     * @param aboveNoise how far everything in the channel together stands above an empty one, dB
     */
    public record Heard(UUID speaker, boolean tones, double quality, double aboveNoise) {
        public static final Heard NOTHING = new Heard(null, false, 0, 0);
    }

    /** A radio that carries speech one way at a time. */
    public final class VoiceSet extends Placed {
        private final Speech speech = new Speech();
        private final Antenna antenna;
        private final Mode mode;
        private final double powerDbm;
        private boolean keyed;
        private volatile Heard heard = Heard.NOTHING;

        // Only the radio thread touches these.
        private double mhz, talkMhz;
        private Receiver receiver;
        private Transmission transmission;
        private boolean talkAtOnce;

        private VoiceSet(Point position, Antenna antenna, Mode mode, double mhz, double talkMhz, double watts, boolean talkAtOnce) {
            super(position);
            this.antenna = antenna;
            this.mode = mode;
            this.mhz = mhz;
            this.talkMhz = talkMhz;
            powerDbm = Decibels.fromWatts(watts);
            keyed = talkAtOnce;
            this.talkAtOnce = talkAtOnce;
        }

        @Override
        void start() {
            receiver = ether.addReceiver(site, antenna, mode, mhz, NOISE_FIGURE_DB);
            send(talkAtOnce);
        }

        @Override
        void end() { send(false); }

        @Override
        void work() {
            if (transmission != null) {
                heard = Heard.NOTHING;
                return;
            }
            heard = hear(receiver);
        }

        private void send(boolean on) {
            if (transmission != null) {
                ether.stop(transmission, ether.now());
                transmission = null;
            }
            if (on) {
                transmission = ether.start(site, antenna, mode, talkMhz, powerDbm, Transmission.ALL_SLOTS, ether.now(), speech);
            }
        }

        public Heard heard() { return heard; }

        public void tune(double listen, double talk) {
            tasks.add(() -> {
                mhz = listen;
                talkMhz = talk;
                receiver.tune(listen);
                send(transmission != null);
            });
        }

        /** What goes out while the key is pressed. */
        public void say(UUID speaker, double quality) {
            speech.speaker = speaker;
            speech.quality = quality;
            speech.tones = false;
        }

        /** Sends on what another set hears. */
        public void relay(Heard heard) {
            say(heard.speaker(), heard.quality());
            speech.tones = heard.tones();
        }

        /** Presses or releases the push-to-talk key. */
        public void key(boolean pressed) {
            if (keyed != pressed) {
                keyed = pressed;
                tasks.add(() -> send(pressed));
            }
        }

        public boolean isKeyed() { return keyed; }

        /** Keeps the transmitter of the same station out of this receiver. */
        public void keepOut(VoiceSet transmitter) { tasks.add(() -> receiver.keepOut(transmitter.site)); }
    }

    /** A wireless network card: Ethernet frames at two megabits in the band from 902 to 928 MHz. */
    public final class RadioCard extends Placed {
        /** Between two looks at the channel, microseconds. */
        private static final long STEP = 1_000;
        private static final double MHZ = 915, WATTS = 0.25, DETECT_DB = 3;
        private static final int WAITING = 64, LONGEST_PAUSE = 8;
        /** Preamble, network number and checksum, bytes. */
        private static final int OVERHEAD = 30;
        private static final Antenna OWN_ANTENNA = Antenna.whip(0, MHZ);
        private static final long MEMORY_MILLIS = 60_000;

        private final Queue<EthernetFrame> heard = new ConcurrentLinkedQueue<>();
        /** Addresses of the others, and when they were last heard. */
        private final Map<Long, Long> stations = new java.util.concurrent.ConcurrentHashMap<>();

        // Only the radio thread touches these.
        private final java.util.ArrayDeque<byte[]> queue = new java.util.ArrayDeque<>();
        private final Antenna antenna;
        private Receiver receiver;
        private Transmission sending;
        private long nextLook;

        private RadioCard(Point position, Antenna antenna) {
            super(position);
            this.antenna = antenna;
        }

        @Override
        void start() {
            receiver = ether.addPacketReceiver(site, antenna, Mode.WAVELAN, MHZ, NOISE_FIGURE_DB, packet -> hear((byte[]) packet.content()));
            cards.add(this);
        }

        @Override
        void end() {
            cards.remove(this);
            ether.removePacketReceiver(receiver);
            if (sending != null) {
                ether.stop(sending, ether.now());
            }
        }

        @Override
        void work() { }

        private boolean isBusy() { return sending != null || !queue.isEmpty(); }

        private void run() {
            long now = ether.now();
            if (sending != null && now >= sending.end()) {
                sending = null;
            }
            if (sending != null || queue.isEmpty() || now < nextLook) {
                return;
            }
            nextLook = now + STEP * random.nextInt(1, LONGEST_PAUSE);
            if (ether.listen(receiver).sinrDb() < DETECT_DB) {
                byte[] frame = queue.remove();
                sending = ether.send(site, antenna, Mode.WAVELAN, MHZ, Decibels.fromWatts(WATTS), now, frame.length + OVERHEAD, frame);
                nextLook = sending.end() + STEP * random.nextInt(1, LONGEST_PAUSE);
            }
        }

        private void hear(byte[] frame) {
            long from = 0;
            for (int i = 6; i < 12; i++) {
                from = from << 8 | frame[i] & 0xFF;
            }
            stations.put(from, System.currentTimeMillis());
            if (heard.size() < WAITING) {
                heard.add(new EthernetFrame(0, frame));
            }
        }

        public void send(List<EthernetFrame> frames) {
            tasks.add(() -> frames.stream().filter(f -> f.data().length >= 12 && queue.size() < WAITING).forEach(f -> queue.add(f.data())));
        }

        /** What came in since the last call. */
        public List<EthernetFrame> takeHeard() {
            List<EthernetFrame> frames = new ArrayList<>();
            for (EthernetFrame frame; (frame = heard.poll()) != null; ) {
                frames.add(frame);
            }
            return frames;
        }

        /** How many other cards were heard in the last minute. */
        public int heardStations() {
            stations.values().removeIf(time -> System.currentTimeMillis() - time > MEMORY_MILLIS);
            return stations.size();
        }
    }

    /** A receiver that belongs to nobody whom it hears. */
    public final class Tap extends Placed {
        private final Antenna antenna;
        private final double mhz;
        private volatile Heard heard = Heard.NOTHING;
        private Receiver receiver;

        private Tap(Point position, Antenna antenna, double mhz) {
            super(position);
            this.antenna = antenna;
            this.mhz = mhz;
        }

        @Override
        void start() { receiver = ether.addReceiver(site, antenna, mhz < 30 ? Mode.AM : Mode.FM, mhz, NOISE_FIGURE_DB); }

        @Override
        void end() { }

        @Override
        void work() { heard = hear(receiver); }

        public Heard heard() { return heard; }
    }

    /**
     * One line of a spectrum.
     *
     * @param dbm power in each of the equal steps from the lowest frequency to the highest
     */
    public record Line(double from, double to, float[] dbm) { }

    /** The receiver of a spectrum analyser. It costs time, so it should be open only while somebody looks. */
    public final class Scan extends Placed {
        public static final int STEPS = 160;
        private static final int INTERVAL = 4;

        /** All that it needs to know, changed together. */
        private record View(Antenna antenna, double from, double to) { }

        private volatile View view;
        private volatile Line line;
        private int ticks;

        private Scan(Point position) { super(position); }

        @Override
        void start() { }

        @Override
        void end() { }

        @Override
        void work() {
            View now = view;
            if (now != null && ticks++ % INTERVAL == 0) {
                line = new Line(now.from, now.to, ether.spectrum(site, now.antenna, now.from, now.to, STEPS, NOISE_FIGURE_DB));
            }
        }

        public void look(Antenna antenna, double from, double to) { view = new View(antenna, from, to); }

        /** The latest line, or null. A new one is another object. */
        public Line line() { return line; }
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
