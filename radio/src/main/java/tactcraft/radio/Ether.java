package tactcraft.radio;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.function.Consumer;

/**
 * The air of one dimension, shared by everything that transmits in it. Times are microseconds and never go back.
 * Not thread-safe: one thread owns it.
 *
 * <p>Congestion is not modelled anywhere: it follows from adding up the power of all transmissions.
 */
public final class Ether {
    /** Thermal noise of one hertz, dBm. */
    private static final double THERMAL_DBM = -174;
    /** Transmissions this far below the noise are left out. */
    private static final double IGNORE_DB = 15;
    /** So are transmissions this far below the signal they would disturb. */
    private static final double HARMLESS_DB = 30;
    /** A receiver does not notice signals further away than this share of its frequency. */
    private static final double BAND = 0.04;
    /** Hills far from an antenna may change without notice, so nothing is remembered for longer. */
    private static final long PATH_LIFETIME = 60_000_000;
    /** Paths of somebody who walks are renewed at most this often. */
    private static final long PATH_REFRESH = 1_000_000;
    /** Antennas on the same block are still a few metres apart, in blocks. */
    private static final double NEAREST = 0.3;

    private final Terrain terrain;
    private final double metresPerBlock;
    private final double fadingPerBlock;
    private final SplittableRandom random;
    private final Map<Long, CachedPath> paths = new HashMap<>();
    private final Map<Mode, List<Receiver>> packetReceivers = new EnumMap<>(Mode.class);
    /** On the air now, or off it but still needed to judge a packet that overlapped with it. */
    private final List<Transmission> transmissions = new ArrayList<>();
    /** Packets that have not been delivered yet. */
    private final List<Transmission> packets = new ArrayList<>();
    private Conditions conditions = new Conditions(1, false);
    private long now;
    private long nextSweep = PATH_LIFETIME;
    private int nextSite;

    /**
     * @param fadingPer1000Blocks extra loss of waves along the ground, dB. Not physics: it keeps a flat world from
     *         being one big room. Waves reflected by the sky are spared.
     */
    public Ether(Terrain terrain, double metresPerBlock, double fadingPer1000Blocks, long seed) {
        if (!(metresPerBlock > 0)) {
            throw new IllegalArgumentException("scale " + metresPerBlock);
        }
        if (!(fadingPer1000Blocks >= 0)) {
            throw new IllegalArgumentException("fading " + fadingPer1000Blocks);
        }
        this.terrain = terrain;
        this.metresPerBlock = metresPerBlock;
        this.fadingPerBlock = fadingPer1000Blocks / 1000;
        this.random = new SplittableRandom(seed);
    }

    public long now() { return now; }

    public void setConditions(Conditions conditions) { this.conditions = conditions; }

    public Site addSite(Point position) { return new Site(nextSite++, position); }

    /** Forgets what is known about paths from sites near this area, because blocks in it changed. */
    public void terrainChanged(Iterable<Site> sites, int minX, int minZ, int maxX, int maxZ) {
        for (Site site : sites) {
            Point p = site.position();
            if (p.x() > minX - Path.NEAR && p.x() < maxX + 1 + Path.NEAR
                    && p.z() > minZ - Path.NEAR && p.z() < maxZ + 1 + Path.NEAR) {
                site.version++;
            }
        }
    }

    // ---- Transmitting ----

    /** Puts a packet on the air. It reaches receivers once {@link #advance} passes its end. */
    public Transmission send(Site site, Antenna antenna, Mode mode, double mhz, double powerDbm, long start, int bytes,
                             Object content) {
        Transmission packet = add(new Transmission(site, antenna, mode, mhz, powerDbm, Transmission.ALL_SLOTS, content,
                start, start + mode.microseconds(bytes)));
        packets.add(packet);
        return packet;
    }

    /** Switches on a carrier: speech, the beacon of a cell, a jammer. It stays until {@link #stop}. */
    public Transmission start(Site site, Antenna antenna, Mode mode, double mhz, double powerDbm, int slot, long start,
                              Object content) {
        return add(new Transmission(site, antenna, mode, mhz, powerDbm, slot, content, start,
                Transmission.UNTIL_STOPPED));
    }

    private Transmission add(Transmission transmission) {
        if (transmission.start < now) {
            throw new IllegalArgumentException("starts at " + transmission.start + ", but it is " + now);
        }
        transmissions.add(transmission);
        return transmission;
    }

    /** Takes a transmission off the air. A packet cut short is lost. */
    public void stop(Transmission transmission, long time) {
        if (time < now) {
            throw new IllegalArgumentException("stops at " + time + ", but it is " + now);
        }
        if (time < transmission.end) {
            transmission.end = Math.max(time, transmission.start);
            packets.remove(transmission);
        }
    }

    // ---- Receiving ----

    public Receiver addReceiver(Site site, Antenna antenna, Mode mode, double mhz, double noiseFigureDb) {
        return new Receiver(site, antenna, mode, mhz, noiseFigureDb, null);
    }

    /** A receiver that is told about every packet it gets, until it is removed. */
    public Receiver addPacketReceiver(Site site, Antenna antenna, Mode mode, double mhz, double noiseFigureDb,
                                      Consumer<Receiver.Packet> onPacket) {
        mode.requireData();
        Receiver receiver = new Receiver(site, antenna, mode, mhz, noiseFigureDb, onPacket);
        packetReceivers.computeIfAbsent(mode, m -> new ArrayList<>()).add(receiver);
        return receiver;
    }

    public void removePacketReceiver(Receiver receiver) {
        packetReceivers.getOrDefault(receiver.mode, List.of()).remove(receiver);
    }

    /** Lets time pass and delivers the packets that ended meanwhile. Everything sent before then must be known. */
    public void advance(long time) {
        if (time < now) {
            throw new IllegalArgumentException("time goes back from " + now + " to " + time);
        }
        now = time;
        List<Transmission> finished = new ArrayList<>();
        long needed = time;
        for (Transmission packet : packets) {
            if (packet.end <= time) {
                finished.add(packet);
            } else {
                needed = Math.min(needed, packet.start);
            }
        }
        packets.removeAll(finished);
        finished.sort(Comparator.comparingLong(Transmission::end));
        List<Runnable> deliveries = new ArrayList<>();
        for (Transmission packet : finished) {
            for (Receiver receiver : packetReceivers.getOrDefault(packet.mode, List.of())) {
                if (receiver.site != packet.site && receiver.understands(packet)) {
                    double signal = strength(packet, receiver, 0);
                    if (survives(packet, receiver, signal)) {
                        var received = new Receiver.Packet(packet, Decibels.fromMilliwatts(signal));
                        deliveries.add(() -> receiver.onPacket.accept(received));
                    }
                }
            }
        }
        long oldest = needed;
        transmissions.removeIf(t -> t.end <= oldest);
        if (now >= nextSweep) {
            nextSweep = now + PATH_LIFETIME;
            paths.values().removeIf(path -> path.expires <= now);
        }
        deliveries.forEach(Runnable::run);  // last, because receivers may answer at once
    }

    /** Whether a packet gets through, given everything that was on the air during any part of it. */
    private boolean survives(Transmission packet, Receiver receiver, double signal) {
        double noise = noise(receiver.mhz, receiver.mode.bandwidth(), receiver.noiseFigureDb);
        double luck = Math.log(random.nextDouble());
        if (packet.mode.logSuccess(signal / noise, packet.end - packet.start) <= luck) {
            return false;  // too weak even on a free channel
        }
        List<Transmission> others = new ArrayList<>();
        List<Double> strengths = new ArrayList<>();
        for (Transmission other : transmissions) {
            if (other != packet && other.start < packet.end && other.end > packet.start) {
                double strength = strength(other, receiver, signal);
                if (strength > 0) {
                    long overlap = Math.min(packet.end, other.end) - Math.max(packet.start, other.start);
                    if (packet.mode.logSuccess(signal / (noise + strength), overlap) <= luck) {
                        return false;  // this one alone was enough, as usual on a crowded channel
                    }
                    others.add(other);
                    strengths.add(strength);
                }
            }
        }
        long[] times = new long[others.size() * 2 + 2];
        int count = 0;
        times[count++] = packet.start;
        times[count++] = packet.end;
        for (Transmission other : others) {
            times[count++] = Math.max(packet.start, other.start);
            times[count++] = Math.min(packet.end, other.end);
        }
        Arrays.sort(times);
        double logChance = 0;
        for (int i = 1; i < count; i++) {
            if (times[i] == times[i - 1]) {
                continue;
            }
            double total = noise;
            for (int k = 0; k < others.size(); k++) {
                if (others.get(k).isOnAir(times[i - 1])) {
                    total += strengths.get(k);
                }
            }
            logChance += packet.mode.logSuccess(signal / total, times[i] - times[i - 1]);
        }
        return luck < logChance;
    }

    /** What a receiver hears now. */
    public Reception listen(Receiver receiver) {
        Transmission best = null;
        double strongest = 0;
        for (Transmission t : transmissions) {
            if (t.isOnAir(now) && t.site != receiver.site && receiver.understands(t)) {
                double strength = strength(t, receiver, strongest);
                if (strength > strongest) {
                    strongest = strength;
                    best = t;
                }
            }
        }
        if (best == null) {
            return Reception.NOTHING;
        }
        double rest = noise(receiver.mhz, receiver.mode.bandwidth(), receiver.noiseFigureDb);
        for (Transmission t : transmissions) {
            if (t != best && t.isOnAir(now)) {
                rest += strength(t, receiver, strongest);
            }
        }
        return new Reception(best, Decibels.fromMilliwatts(strongest), Decibels.log(strongest / rest));
    }

    /** All power in the channel, noise included, dBm. For squelch, and for modems that wait for a free channel. */
    public double level(Receiver receiver) {
        double total = noise(receiver.mhz, receiver.mode.bandwidth(), receiver.noiseFigureDb);
        for (Transmission t : transmissions) {
            if (t.isOnAir(now)) {
                total += strength(t, receiver, 0);
            }
        }
        return Decibels.fromMilliwatts(total);
    }

    /** What {@link #level} shows on an empty channel. */
    public double emptyLevel(Receiver receiver) {
        return Decibels.fromMilliwatts(noise(receiver.mhz, receiver.mode.bandwidth(), receiver.noiseFigureDb));
    }

    /** One line of a spectrum analyser: the power in each of the equal steps between two frequencies, dBm. */
    public float[] spectrum(Site site, Antenna antenna, double fromMhz, double toMhz, int steps, double noiseFigureDb) {
        double step = (toMhz - fromMhz) / steps;
        double[] power = new double[steps];
        for (int i = 0; i < steps; i++) {
            power[i] = noise(fromMhz + step * (i + 0.5), step * 1e6, noiseFigureDb);
        }
        for (Transmission t : transmissions) {
            double reach = Math.max(t.mode.bandwidth() * 4e-6, step);
            if (!t.isOnAir(now) || t.mhz + reach < fromMhz || t.mhz - reach > toMhz) {
                continue;
            }
            double arriving = arriving(t, site, antenna,
                    THERMAL_DBM + 10 * Math.log10(step * 1e6) - IGNORE_DB);
            int first = Math.max(0, (int) ((t.mhz - reach - fromMhz) / step));
            int last = Math.min(steps - 1, (int) ((t.mhz + reach - fromMhz) / step));
            for (int i = first; arriving > 0 && i <= last; i++) {
                double offset = Math.abs(fromMhz + step * (i + 0.5) - t.mhz) * 1e6;
                power[i] += arriving * share(offset, t.mode.bandwidth(), step * 1e6);
            }
        }
        float[] result = new float[steps];
        for (int i = 0; i < steps; i++) {
            result[i] = (float) Decibels.fromMilliwatts(power[i]);
        }
        return result;
    }

    // ---- Physics ----

    private double noise(double mhz, double bandwidth, double noiseFigureDb) {
        double receiver = Math.pow(10, noiseFigureDb / 10) - 1;
        return Decibels.toMilliwatts(THERMAL_DBM) * bandwidth * (1 + receiver + conditions.outsideNoise(mhz));
    }

    /**
     * Power of a transmission inside the channel of a receiver, mW; 0 if it cannot matter.
     *
     * @param wanted power of the signal this one would disturb, or 0 if it counts by itself
     */
    private double strength(Transmission t, Receiver receiver, double wanted) {
        double offset = Math.abs(t.mhz - receiver.mhz);
        double bandwidth = receiver.mode.bandwidth();
        if (offset > BAND * receiver.mhz + (t.mode.bandwidth() + bandwidth) / 2e6 || !receiver.sharesSlot(t)
                || t.site == receiver.filtered) {
            return 0;
        }
        double share = share(offset * 1e6, t.mode.bandwidth(), bandwidth);
        double least = THERMAL_DBM + Decibels.log(bandwidth) - IGNORE_DB;
        if (wanted > 0) {
            least = Math.max(least, Decibels.fromMilliwatts(wanted) - HARMLESS_DB);
        }
        return arriving(t, receiver.site, receiver.antenna, least - Decibels.log(share)) * share;
    }

    /**
     * The part of a transmission that falls into a channel. Outside its own channel a transmitter is 40 dB weaker,
     * and further off 80 dB, which is still a lot next to a mast.
     */
    static double share(double offset, double transmitted, double received) {
        double overlap = Math.min(Math.min(transmitted, received), (transmitted + received) / 2 - offset);
        double inside = Math.max(0, overlap / transmitted);
        double gap = Math.max(0, offset - (transmitted + received) / 2) / transmitted;
        double leak = Math.pow(10, -(4 + Math.min(4, gap * 2))) * Math.min(1, received / transmitted);
        return Math.max(inside, leak);
    }

    /** Power that arrives at an antenna, mW, or 0 if it is less than the given level. */
    private double arriving(Transmission t, Site site, Antenna antenna, double least) {
        Point from = t.site.position();
        Point to = site.position();
        double metres = Math.max(NEAREST, from.distance(to)) * metresPerBlock;
        double fading = metres / metresPerBlock * fadingPerBlock;
        double free = 2 * Decibels.log(t.mhz * metres) - 27.6 + fading;
        double sky = t.mhz > 30 ? Double.POSITIVE_INFINITY : conditions.skyLoss(t.mhz, metres / 1000);
        double most = t.powerDbm + t.antenna.bestGain(t.mhz) + antenna.bestGain(t.mhz);
        if (most - Math.min(free, sky) < least) {
            return 0;  // decided without looking at the terrain, as for most pairs in a big world
        }
        double ground = free;
        if (site != t.site) {
            Path path = path(t.site, site, t.mhz);
            // Low antennas lose more with distance, because the reflection from the ground cancels the wave.
            double surface = surfaceHeight(t.mhz);
            double a = Math.hypot(path.heightA() * metresPerBlock, surface);
            double b = Math.hypot(path.heightB() * metresPerBlock, surface);
            ground = Math.max(free, 2 * Decibels.log(metres * metres / (a * b)) + fading) + path.obstacleDb();
        }
        double bearing = from.bearingTo(to);
        double gains = t.powerDbm + t.antenna.gain(t.mhz, bearing) + antenna.gain(t.mhz, bearing + 180);
        double power = Decibels.toMilliwatts(gains - ground) + Decibels.toMilliwatts(gains - sky);
        return power < Decibels.toMilliwatts(least) ? 0 : power;
    }

    /** Loss of a straight radio link between two dishes, dB, with everything in its way. */
    public double linkLoss(Site a, Site b, double mhz) {
        double metres = Math.max(NEAREST, a.position().distance(b.position())) * metresPerBlock;
        return 2 * Decibels.log(mhz * metres) - 27.6 + metres / metresPerBlock * fadingPerBlock + path(a, b, mhz).obstacleDb();
    }

    /** Long waves follow the ground as if the antenna were at least this high, metres. */
    private static double surfaceHeight(double mhz) {
        double wave = 299.792458 / mhz;
        return wave / (2 * Math.PI) * Math.sqrt(Math.hypot(16, 0.3 * wave));
    }

    private Path path(Site from, Site to, double mhz) {
        Site a = from.id < to.id ? from : to;
        Site b = a == from ? to : from;
        // Obstacles change slowly with frequency: a sixth of an octave is close enough.
        int band = (int) Math.round(Math.log(mhz) / Math.log(2) * 6);
        // Multiplying spreads neighbouring numbers over the whole hash table.
        long key = ((long) a.id << 36 ^ (long) b.id << 8 ^ band) * 0x9E3779B97F4A7C15L;
        CachedPath cached = paths.get(key);
        if (cached == null || cached.expires <= now
                || (cached.versionA != a.version || cached.versionB != b.version) && cached.renewable <= now) {
            Path path = Path.compute(terrain, a.position(), b.position(), Math.pow(2, band / 6.0), metresPerBlock);
            // Spread over time, so that a big network does not have to be recomputed in one tick.
            long lifetime = PATH_LIFETIME / 2 + random.nextLong(PATH_LIFETIME / 2);
            cached = new CachedPath(path, a.version, b.version, now + PATH_REFRESH, now + lifetime);
            paths.put(key, cached);
        }
        return cached.path;
    }

    private record CachedPath(Path path, int versionA, int versionB, long renewable, long expires) { }
}
