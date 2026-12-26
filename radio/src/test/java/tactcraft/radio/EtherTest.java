package tactcraft.radio;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

class EtherTest {
    private static final double VHF = 145, UHF = 435, CB = 27.185;
    private static final double FIVE_WATTS = Decibels.fromWatts(5);
    private static final double HAND = FlatWorld.GROUND + 1.6;

    private final FlatWorld world = new FlatWorld();
    private Ether ether = new Ether(world, 10, 0, 1);

    private Site site(double x, double z) { return ether.addSite(new Point(x, HAND, z)); }

    private Site site(double x, double y, double z) { return ether.addSite(new Point(x, y, z)); }

    private Transmission talk(Site site, Mode mode, double mhz, double dbm) {
        return ether.start(site, Antenna.whip(0, mhz), mode, mhz, dbm, Transmission.ALL_SLOTS, ether.now(), "talk");
    }

    private Reception hear(Site site, Mode mode, double mhz) {
        return ether.listen(ether.addReceiver(site, Antenna.whip(0, mhz), mode, mhz, 7));
    }

    /** Signal of a 5 W FM set between two places. */
    private double signal(Site from, Site to, double mhz) {
        Transmission t = talk(from, Mode.FM, mhz, FIVE_WATTS);
        double result = hear(to, Mode.FM, mhz).signalDbm();
        ether.stop(t, ether.now());
        return result;
    }

    // ---- Losses ----

    @Test
    void freeSpaceLossMatchesTheFormula() {
        // 1 km at 145 MHz: 32.4 + 43.2 = 75.7 dB. High masts, so the ground does not matter.
        assertEquals(37 - 75.7, signal(site(0, 200, 0), site(100, 200, 0), VHF), 0.2);
    }

    @Test
    void lowAntennasLoseFortyDecibelsPerDecade() {
        Site from = site(0, 0);
        assertEquals(40, signal(from, site(300, 0), VHF) - signal(from, site(3000, 0), VHF), 0.5);
    }

    @Test
    void fadingShortensOnlyLongWaysAlongTheGround() {
        double near = signal(site(0, 0), site(100, 0), VHF), far = signal(site(0, 0), site(3000, 0), VHF);
        ether.setConditions(new Conditions(0, false));
        talk(site(0, 0), Mode.SSB, 3.6, 50);
        double sky = hear(site(100_000, 0), Mode.SSB, 3.6).signalDbm();
        ether = new Ether(world, 10, 10, 1);
        assertEquals(near - 1, signal(site(0, 0), site(100, 0), VHF), 0.01);
        assertEquals(far - 30, signal(site(0, 0), site(3000, 0), VHF), 0.01);
        ether.setConditions(new Conditions(0, false));
        talk(site(0, 0), Mode.SSB, 3.6, 50);
        assertEquals(sky, hear(site(100_000, 0), Mode.SSB, 3.6).signalDbm(), 0.1);
    }

    @Test
    void waysBackAndForthAreTheSame() {
        Ether hills = new Ether(new FlatWorld(EtherTest::hills), 10, 0, 1);
        SplittableRandom random = new SplittableRandom(5);
        for (int i = 0; i < 200; i++) {
            Point a = new Point(random.nextInt(2000), 0, random.nextInt(2000));
            Point b = new Point(random.nextInt(2000), 0, random.nextInt(2000));
            ether = hills;
            Site sa = site(a.x(), hills((int) a.x(), (int) a.z()) + 2, a.z());
            Site sb = site(b.x(), hills((int) b.x(), (int) b.z()) + 2, b.z());
            assertEquals(signal(sa, sb, VHF), signal(sb, sa, VHF), 1e-6);
        }
    }

    static int hills(int x, int z) {
        return (int) (80 + 25 * Math.sin(x / 90.0) * Math.cos(z / 70.0) + 10 * Math.sin((x + z) / 23.0));
    }

    @Test
    void materialsShieldByKind() {
        double open = signal(site(-10, 0), site(10, 0), UHF);
        double last = open + 0.1;
        for (Material material : new Material[] {Material.WOOD, Material.STONE, Material.METAL}) {
            world.blocks.clear();
            world.fill(0, 64, -30, 0, 104, 30, material);
            double shielded = signal(site(-10, 0), site(10, 0), UHF);
            assertTrue(shielded < last - 1, material + ": " + shielded + " after " + last);
            last = shielded;
        }
        world.blocks.clear();
        world.fill(0, 64, -30, 0, 104, 30, Material.WOOD);
        assertTrue(open - signal(site(-10, 0), site(10, 0), UHF) < 3);
    }

    @Test
    void metalBoxesAndDeepCavesAreSilent() {
        world.fill(-2, 64, -2, 2, 68, 2, Material.METAL);
        world.fill(-1, 65, -1, 1, 67, 1, Material.AIR);
        double boxed = signal(site(0, 0), site(500, 0), VHF);
        world.blocks.clear();
        double open = signal(site(0, 0), site(500, 0), VHF);
        assertTrue(open - boxed > 20, open + " and " + boxed);
        assertEquals(Double.NEGATIVE_INFINITY, signal(site(0, 20, 0), site(500, 0), VHF));
    }

    @Test
    void hillsShadeLowFrequenciesLessAndMastsSeeOverThem() {
        FlatWorld ridge = new FlatWorld((x, z) -> x > 480 && x < 520 ? 100 : 64);
        double[] shade = new double[2];
        double mast = 0;
        for (int i = 0; i < 2; i++) {
            double mhz = i == 0 ? CB : UHF;
            ether = new Ether(world, 10, 0, 1);
            double flat = signal(site(0, 0), site(1000, 0), mhz);
            ether = new Ether(ridge, 10, 0, 1);
            shade[i] = flat - signal(site(0, 0), site(1000, 0), mhz);
            mast = signal(site(0, 140, 0), site(1000, 140, 0), mhz) - (flat - shade[i]);
        }
        assertTrue(shade[0] > 5 && shade[1] > shade[0] + 5, shade[0] + " and " + shade[1]);
        assertTrue(mast > 30, "a mast gains " + mast);
    }

    @Test
    void changedBlocksNearAnAntennaCount() {
        Site from = site(0, 0), to = site(200, 0);
        double open = signal(from, to, VHF);
        world.fill(5, 64, -30, 5, 104, 30, Material.METAL);
        assertEquals(open, signal(from, to, VHF), 1e-9, "remembered");
        ether.terrainChanged(List.of(from, to), 0, -16, 15, 15);
        ether.advance(ether.now() + 1_000_000);
        assertTrue(signal(from, to, VHF) < open - 10);
        ether.advance(ether.now() + 1_000_000);
        from.moveTo(new Point(100, HAND, 0));
        assertTrue(signal(from, to, VHF) > open);
    }

    // ---- Antennas ----

    @Test
    void beamsPointAndWrongLengthsLose() {
        Antenna beam = Antenna.beam(10, VHF, 90, 60);
        assertEquals(10, beam.gain(VHF, 90), 1e-9);
        assertEquals(7, beam.gain(VHF, 120), 1e-9);
        assertEquals(-15, beam.gain(VHF, 270), 1e-9);
        assertTrue(Antenna.whip(0, CB).gain(VHF, 0) < -25);
        assertEquals(90, new Point(0, 0, 0).bearingTo(new Point(5, 0, 0)), 1e-9);
        assertEquals(0, new Point(0, 0, 0).bearingTo(new Point(0, 0, -5)), 1e-9);
    }

    @Test
    void turningABeamFindsATransmitter() {
        talk(site(300, -300), Mode.FM, VHF, FIVE_WATTS);
        Receiver finder = ether.addReceiver(site(0, 0), Antenna.beam(10, VHF, 0, 40), Mode.FM, VHF, 7);
        int best = 0;
        double most = Double.NEGATIVE_INFINITY;
        for (int bearing = 0; bearing < 360; bearing += 5) {
            finder.setAntenna(Antenna.beam(10, VHF, bearing, 40));
            double level = ether.level(finder);
            if (level > most) {
                most = level;
                best = bearing;
            }
        }
        assertEquals(45, best);
    }

    // ---- Noise ----

    @Test
    void anEmptyChannelHasTheExpectedNoise() {
        Receiver quiet = ether.addReceiver(site(0, 0), Antenna.whip(0, 900), Mode.FM, 900, 7);
        assertEquals(-174 + 41 + 7, ether.level(quiet), 0.5);
        ether.setConditions(new Conditions(1, true));
        Receiver low = ether.addReceiver(site(0, 0), Antenna.whip(0, 3.5), Mode.SSB, 3.5, 7);
        double storm = ether.level(low);
        ether.setConditions(new Conditions(1, false));
        assertTrue(storm - ether.level(low) > 15);
        assertEquals(-174 + 41 + 7, ether.level(quiet), 0.5);
    }

    @Test
    void handheldsReachSensibleDistances() {
        assertTrue(reach(Mode.FM, VHF, FIVE_WATTS) > 1500);
        assertTrue(reach(Mode.FM, VHF, FIVE_WATTS) < 8000);
        assertTrue(reach(Mode.AM, CB, Decibels.fromWatts(4)) > 500);
        assertTrue(reach(Mode.AM, CB, Decibels.fromWatts(4)) < 5000);
    }

    /** The distance in blocks at which speech becomes half unintelligible over flat land. */
    private double reach(Mode mode, double mhz, double dbm) {
        Site from = site(0, 0);
        Antenna rubber = Antenna.whip(-5, mhz);
        Transmission t = ether.start(from, rubber, mode, mhz, dbm, Transmission.ALL_SLOTS, ether.now(), "talk");
        double distance = 50;
        while (ether.listen(ether.addReceiver(site(distance, 0), rubber, mode, mhz, 7)).voiceQuality() > 0.5) {
            distance *= 1.05;
        }
        ether.stop(t, ether.now());
        return distance;
    }

    @Test
    void shortWaveGoesAroundTheWorldDependingOnTheHour() {
        Site far = site(100_000, 0);  // 1000 km
        ether.setConditions(new Conditions(0, false));
        Transmission low = talk(site(0, 0), Mode.SSB, 3.6, 50);
        assertTrue(hear(far, Mode.SSB, 3.6).voiceQuality() > 0.8, "80 m carries far at night");
        ether.setConditions(new Conditions(1, false));
        assertTrue(hear(far, Mode.SSB, 3.6).voiceQuality() < 0.2, "and is absorbed by day");
        ether.stop(low, ether.now());
        talk(site(0, 0), Mode.SSB, 14.2, 50);
        assertTrue(hear(far, Mode.SSB, 14.2).voiceQuality() > 0.8, "20 m works by day");
        assertTrue(hear(site(20_000, 0), Mode.SSB, 14.2).voiceQuality() < 0.2, "but skips what is nearer");
        ether.setConditions(new Conditions(0, false));
        assertTrue(hear(far, Mode.SSB, 14.2).voiceQuality() < 0.2, "and closes at night");
    }

    // ---- Interference ----

    @Test
    void theStrongerFmSignalWinsAndEqualOnesRuinEachOther() {
        Site listener = site(0, 0);
        talk(site(100, 0), Mode.FM, VHF, FIVE_WATTS);
        Transmission rival = talk(site(-1000, 0), Mode.FM, VHF, FIVE_WATTS);
        assertTrue(hear(listener, Mode.FM, VHF).voiceQuality() > 0.95);
        ether.stop(rival, ether.now());
        talk(site(-100, 0), Mode.FM, VHF, FIVE_WATTS);
        assertTrue(hear(listener, Mode.FM, VHF).voiceQuality() < 0.05);
    }

    @Test
    void aStrongNeighbourLeaksIntoTheNextChannel() {
        Site listener = site(0, 0);
        talk(site(1500, 0), Mode.FM, VHF, FIVE_WATTS);
        assertTrue(hear(listener, Mode.FM, VHF).voiceQuality() > 0.9);
        Transmission near = talk(site(5, 0), Mode.FM, VHF + 0.0125, FIVE_WATTS);
        assertTrue(hear(listener, Mode.FM, VHF).voiceQuality() < 0.1, "next channel");
        ether.stop(near, ether.now());
        near = talk(site(400, 0), Mode.FM, VHF + 0.0125, FIVE_WATTS);
        assertTrue(hear(listener, Mode.FM, VHF).voiceQuality() > 0.9, "next channel, far away");
        ether.stop(near, ether.now());
        talk(site(5, 0), Mode.FM, UHF, FIVE_WATTS);
        assertTrue(hear(listener, Mode.FM, VHF).voiceQuality() > 0.9, "another band");
    }

    @Test
    void jammersDrownTheirSurroundingsOnly() {
        talk(site(300, 0), Mode.FM, VHF, FIVE_WATTS);
        talk(site(-50, 0), Mode.NOISE, VHF + 0.2, Decibels.fromWatts(20));
        assertTrue(hear(site(0, 0), Mode.FM, VHF).voiceQuality() < 0.05);
        assertTrue(hear(site(320, 0), Mode.FM, VHF).voiceQuality() > 0.9);
    }

    @Test
    void waveLanDisturbsGsmPhones() {
        double uplink = 890.2 + 0.2 * 90;  // 908.2 MHz, where the two bands overlap
        ether.start(site(1000, 0), Antenna.whip(0, 900), Mode.GSM, uplink, 33, 2, 0, "call");
        Receiver tower = ether.addReceiver(site(0, 90, 0), Antenna.whip(10, 900), Mode.GSM, uplink, 5);
        tower.selectSlot(2);
        assertTrue(ether.listen(tower).voiceQuality() > 0.95);
        ether.start(site(60, 0), Antenna.whip(0, 915), Mode.WAVELAN, 915, 24, Transmission.ALL_SLOTS, 0, "lan");
        assertTrue(ether.listen(tower).voiceQuality() < 0.5);
    }

    // ---- GSM ----

    @Test
    void gsmPairsWorkBothWaysAndSlotsShareACarrier() {
        Site tower = site(0, 94, 0), first = site(300, 0), second = site(0, 300);
        Antenna mast = Antenna.whip(10, 925), phone = Antenna.whip(0, 925);
        double up = 900, down = 945;
        ether.start(tower, mast, Mode.GSM, down, 43, Transmission.ALL_SLOTS, 0, "beacon");
        ether.start(first, phone, Mode.GSM, up, 33, 1, 0, "first");
        ether.start(second, phone, Mode.GSM, up, 33, 2, 0, "second");
        for (int slot = 1; slot <= 2; slot++) {
            Receiver receiver = ether.addReceiver(tower, mast, Mode.GSM, up, 5);
            receiver.selectSlot(slot);
            Reception call = ether.listen(receiver);
            assertEquals(slot == 1 ? "first" : "second", call.strongest().content());
            assertTrue(call.voiceQuality() > 0.99, "the tower hears while it transmits: " + call.sinrDb());
        }
        assertTrue(ether.listen(ether.addReceiver(first, phone, Mode.GSM, down, 9)).voiceQuality() > 0.99);
    }

    @Test
    void cellsOnTheSameChannelNeedDistance() {
        Antenna mast = Antenna.whip(10, 945), phone = Antenna.whip(0, 945);
        ether.start(site(0, 94, 0), mast, Mode.GSM, 945, 43, Transmission.ALL_SLOTS, 0, "home");
        Receiver receiver = ether.addReceiver(site(400, 0), phone, Mode.GSM, 945, 9);
        Transmission near = ether.start(site(900, 94, 0), mast, Mode.GSM, 945, 43, Transmission.ALL_SLOTS, 0, "near");
        assertTrue(ether.listen(receiver).voiceQuality() < 0.2);
        ether.stop(near, 0);
        Transmission other = ether.start(site(900, 94, 0), mast, Mode.GSM, 945.4, 43, Transmission.ALL_SLOTS, 0, "other");
        assertTrue(ether.listen(receiver).voiceQuality() > 0.99, "two channels apart");
        ether.stop(other, 0);
        ether.start(site(5000, 94, 0), mast, Mode.GSM, 945, 43, Transmission.ALL_SLOTS, 0, "far");
        assertTrue(ether.listen(receiver).voiceQuality() > 0.95, "same channel, far away");
    }

    @Test
    void aPhoneMayHearATowerThatDoesNotHearIt() {
        Antenna mast = Antenna.whip(10, 925), phone = Antenna.whip(0, 925);
        Site tower = site(0, 94, 0);
        ether.start(tower, mast, Mode.GSM, 945, 46, Transmission.ALL_SLOTS, 0, "beacon");
        double distance = 100;
        double down;
        double up;
        do {
            distance *= 1.05;
            Site place = site(distance, 0);
            Transmission call = ether.start(place, phone, Mode.GSM, 900, 29, 1, 0, "call");
            down = ether.listen(ether.addReceiver(place, phone, Mode.GSM, 945, 9)).voiceQuality();
            up = ether.listen(ether.addReceiver(tower, mast, Mode.GSM, 900, 5)).voiceQuality();
            ether.stop(call, 0);
        } while (up > 0.5);
        assertTrue(down > 0.95);
    }

    @Test
    void cellChannelsStayInTheBandAndApart() {
        for (boolean gsm : new boolean[] {true, false}) {
            List<Double> used = new ArrayList<>();
            for (int slot = 0; slot < 5 * CellChannel.SLOTS; slot++) {
                CellChannel channel = CellChannel.of(gsm, 122, slot);  // goes round the end of the band
                assertTrue(channel.uplink() > 890 && channel.uplink() < 915, "" + channel);
                assertEquals(45, channel.downlink() - channel.uplink(), 1e-9);
                used.add(channel.uplink());
            }
            assertEquals(gsm ? 5 : 40, used.stream().distinct().count());
        }
    }

    @Test
    void aHillBreaksALinkOfDishes() {
        ether = new Ether(new FlatWorld((x, z) -> x > 900 && x < 1100 ? 120 : FlatWorld.GROUND), 10, 0, 1);
        double open = ether.linkLoss(site(0, 84, 0), site(0, 84, 2000), 7000);
        assertEquals(92.4 + 20 * Math.log10(20 * 7), open, 1.5);  // free space
        assertTrue(ether.linkLoss(site(0, 84, 0), site(2000, 84, 0), 7000) > open + 25);
    }

    // ---- Packets ----

    private final List<Object> received = new ArrayList<>();

    private Receiver modem(Site site) {
        return ether.addPacketReceiver(site, Antenna.whip(0, VHF), Mode.AFSK_1200, VHF, 7,
                packet -> received.add(packet.content()));
    }

    private Transmission send(Site site, long start, Object content) {
        return ether.send(site, Antenna.whip(0, VHF), Mode.AFSK_1200, VHF, FIVE_WATTS, start, 150, content);
    }

    @Test
    void packetsTakeTheirTimeAndArriveOnce() {
        Site sender = site(0, 0);
        modem(sender);
        modem(site(100, 0));
        send(sender, 0, "hello");
        ether.advance(999_999);
        assertEquals(List.of(), received);
        ether.advance(1_000_000);
        ether.advance(2_000_000);
        assertEquals(List.of("hello"), received);
    }

    @Test
    void overlappingPacketsCollideUnlessOneIsMuchStronger() {
        modem(site(0, 0));
        send(site(200, 0), 0, "a");
        send(site(-200, 0), 900_000, "b");  // overlaps with the last tenth
        ether.advance(3_000_000);
        assertEquals(List.of(), received);
        send(site(100, 0), 3_000_000, "strong");
        send(site(-2000, 0), 3_000_000, "weak");
        ether.advance(6_000_000);
        assertEquals(List.of("strong"), received);
        send(site(200, 0), 6_000_000, "c");
        send(site(-200, 0), 7_000_000, "d");  // starts the moment the other ends
        ether.advance(9_000_000);
        assertEquals(List.of("strong", "c", "d"), received);
    }

    @Test
    void aCollisionCountsEvenIfTheOtherSignalIsGoneByTheEnd() {
        modem(site(0, 0));
        Transmission talk = talk(site(-100, 0), Mode.FM, VHF, FIVE_WATTS);
        send(site(100, 0), 0, "a");
        ether.advance(100_000);
        ether.stop(talk, 200_000);
        ether.advance(500_000);
        ether.advance(1_000_000);
        assertEquals(List.of(), received);
    }

    @Test
    void aStationThatTalksIsDeafAndAStoppedPacketIsLost() {
        Site a = site(0, 0), b = site(300, 0);
        modem(a);
        modem(b);
        send(a, 0, "a");
        send(b, 0, "b");
        ether.advance(1_000_000);
        assertEquals(List.of(), received);
        ether.stop(send(a, 1_000_000, "cut"), 1_500_000);
        ether.advance(3_000_000);
        assertEquals(List.of(), received);
    }

    @Test
    void receiversMayAnswerAtOnce() {
        Site a = site(0, 0), b = site(300, 0);
        modem(a);
        ether.addPacketReceiver(b, Antenna.whip(0, VHF), Mode.AFSK_1200, VHF, 7,
                packet -> send(b, ether.now(), "pong"));
        send(a, 0, "ping");
        ether.advance(1_000_000);
        ether.advance(2_000_000);
        assertEquals(List.of("pong"), received);
    }

    @Test
    void theChannelSaturatesWhenEveryoneTalksAtOnce() {
        double light = delivered(5), full = delivered(40), crowded = delivered(400);
        assertTrue(light > 0.75, "light " + light);
        assertTrue(full < light && crowded < 0.1, "full " + full + ", crowded " + crowded);
    }

    /** Share of packets that get through when this many are sent at random moments of 100 seconds. */
    private double delivered(int count) {
        ether = new Ether(world, 10, 0, 7);
        received.clear();
        modem(site(0, 0));
        SplittableRandom random = new SplittableRandom(count);
        for (int i = 0; i < count; i++) {
            double angle = random.nextDouble(2 * Math.PI);
            send(site(200 * Math.cos(angle), 200 * Math.sin(angle)), random.nextLong(100_000_000), i);
        }
        ether.advance(200_000_000);
        return (double) received.size() / count;
    }

    // ---- Spectrum ----

    @Test
    void theAnalyserShowsWhoIsWhere() {
        Site analyser = site(0, 0);
        talk(site(200, 0), Mode.FM, 145.25, FIVE_WATTS);
        float[] line = ether.spectrum(analyser, Antenna.whip(0, VHF), 144, 146, 200, 7);
        int peak = 0;
        for (int i = 0; i < line.length; i++) {
            peak = line[i] > line[peak] ? i : peak;
        }
        assertTrue(Math.abs(peak - 125) <= 1, "peak at " + peak);
        assertEquals(-174 + 40 + 10, line[10], 1.5);
        double total = 0;
        for (int i = 115; i < 135; i++) {
            total += Decibels.toMilliwatts(line[i]);
        }
        assertEquals(hear(analyser, Mode.FM, 145.25).signalDbm(), Decibels.fromMilliwatts(total), 1.5);
    }

    /** The band is shared: a voice set brings out the tones of a packet, and fast packets as noise. */
    @Test
    void aVoiceSetPlaysPackets() {
        Site modem = site(0, 0), walkie = site(50, 0);
        Transmission packet = talk(modem, Mode.AFSK_1200, VHF, FIVE_WATTS);
        Reception heard = hear(walkie, Mode.FM, VHF);
        assertSame(packet, heard.strongest());
        assertEquals(Mode.Sound.TONES, heard.sound());
        assertTrue(heard.voiceQuality(Mode.FM) > 0.95);
        assertNull(hear(walkie, Mode.FM, VHF + 0.025).sound(), "the next channel");
        assertNull(hear(walkie, Mode.FSK_9600, VHF).sound(), "another modem");
        ether.stop(packet, ether.now());
        talk(modem, Mode.FSK_9600, VHF, FIVE_WATTS);
        assertEquals(Mode.Sound.NOISE, hear(walkie, Mode.FM, VHF).sound());
        assertNull(hear(walkie, Mode.AM, VHF).sound(), "another modulation");
        Receiver set = ether.addReceiver(walkie, Antenna.whip(0, VHF), Mode.FM, VHF, 7);
        assertTrue(ether.level(set) > ether.emptyLevel(set) + 20, "it opens the squelch all the same");
        talk(site(50, 5), Mode.FM, VHF, FIVE_WATTS);
        assertEquals(Mode.Sound.SPEECH, hear(walkie, Mode.FM, VHF).sound());
    }
}
