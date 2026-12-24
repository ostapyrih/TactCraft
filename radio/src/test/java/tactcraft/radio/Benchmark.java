package tactcraft.radio;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;

/** A busy server: how long the ether takes per game tick. */
final class Benchmark {
    private static final long TICK = 50_000;
    private static final int WORLD = 10_000, TICKS = 400;

    /** The mod looks heights up in a table too. */
    private static final short[] HEIGHTS = new short[WORLD * WORLD];

    static {
        for (int i = 0; i < HEIGHTS.length; i++) {
            HEIGHTS[i] = (short) EtherTest.hills(i / WORLD, i % WORLD);
        }
    }

    private static int height(int x, int z) {
        return HEIGHTS[Math.clamp(x, 0, WORLD - 1) * WORLD + Math.clamp(z, 0, WORLD - 1)];
    }

    private final SplittableRandom random = new SplittableRandom(1);
    private final Ether ether = new Ether(new FlatWorld(Benchmark::height), 10, 10, 1);

    public static void main(String[] args) {
        for (int scale : new int[] {1, 1, 2, 4}) {  // the first round warms up the compiler
            new Benchmark().run(100 * scale, 50 * scale, 25 * scale, 50 * scale);
        }
    }

    private Site site(double up) {
        int x = random.nextInt(WORLD), z = random.nextInt(WORLD);
        return ether.addSite(new Point(x, EtherTest.hills(x, z) + up, z));
    }

    private void run(int modems, int radios, int towers, int calls) {
        List<Site> modemSites = new ArrayList<>();
        List<Receiver> listeners = new ArrayList<>();
        List<Site> walkers = new ArrayList<>();
        int[] arrived = new int[1];
        for (int i = 0; i < modems; i++) {
            Site site = site(10);
            modemSites.add(site);
            ether.addPacketReceiver(site, Antenna.whip(3, 145), Mode.AFSK_1200, modemChannel(i), 7, p -> arrived[0]++);
        }
        // Half of the radios talk, and everybody walks.
        for (int i = 0; i < radios; i++) {
            Site site = site(1.6);
            walkers.add(site);
            double mhz = 433 + 0.0125 * (i / 2 % 16);
            if (i % 2 == 0) {
                ether.start(site, Antenna.whip(-3, 435), Mode.FM, mhz, 37, Transmission.ALL_SLOTS, 0, "voice");
            } else {
                listeners.add(ether.addReceiver(site, Antenna.whip(-3, 435), Mode.FM, mhz, 7));
            }
        }
        for (int i = 0; i < towers; i++) {
            Site site = site(30);
            double down = 935.2 + 0.4 * (i % 12);
            ether.start(site, Antenna.whip(10, 925), Mode.GSM, down, 43, Transmission.ALL_SLOTS, 0, "beacon");
            Receiver up = ether.addReceiver(site, Antenna.whip(10, 925), Mode.GSM, down - 45, 5);
            up.selectSlot(1);
            listeners.add(up);
        }
        for (int i = 0; i < calls; i++) {
            Site site = site(1.6);
            walkers.add(site);
            double up = 890.2 + 0.4 * (i % 12);
            ether.start(site, Antenna.whip(-3, 925), Mode.GSM, up, 33, i % 8, 0, "call");
            listeners.add(ether.addReceiver(site, Antenna.whip(-3, 925), Mode.GSM, up + 45, 9));
        }

        long[] nanos = new long[TICKS];
        long[] free = new long[modems];
        double[] quality = new double[1];
        for (int tick = 0; tick < TICKS; tick++) {
            long began = System.nanoTime();
            long now = tick * TICK;
            for (int i = 0; i < modems; i++) {
                if (free[i] <= now && random.nextInt(60) == 0) {
                    free[i] = ether.send(modemSites.get(i), Antenna.whip(3, 145), Mode.AFSK_1200, modemChannel(i), 44,
                            now + random.nextLong(TICK), 128, i).end();
                }
            }
            ether.advance(now + TICK);
            for (int i = tick % 4; i < listeners.size(); i += 4) {  // each five times a second
                quality[0] += ether.listen(listeners.get(i)).sinrDb();
            }
            for (int i = tick % 10; i < walkers.size(); i += 10) {
                Point p = walkers.get(i).position();
                walkers.get(i).moveTo(new Point(p.x() + 2, EtherTest.hills((int) p.x() + 2, (int) p.z()) + 1.6, p.z()));
            }
            nanos[tick] = System.nanoTime() - began;
        }
        long first = nanos[0];
        Arrays.sort(nanos);
        System.out.printf("%4d modems, %3d radios, %3d towers, %3d calls: average %.2f ms, 99%% under %.2f ms, "
                        + "worst %.1f ms, first %.1f ms per tick; %d packets arrived%n", modems, radios, towers, calls,
                Arrays.stream(nanos).average().orElse(0) / 1e6, nanos[TICKS * 99 / 100] / 1e6,
                nanos[TICKS - 1] / 1e6, first / 1e6, arrived[0]);
    }

    private static double modemChannel(int i) { return 144.8 + 0.025 * (i % 8); }
}
