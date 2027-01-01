package tactcraft.mod.test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import tactcraft.emulator.SerialEvent;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.RadioModemBlockEntity;
import tactcraft.mod.network.RadioPayload;
import tactcraft.mod.radio.AnalyzerBlockEntity;
import tactcraft.mod.radio.BaseStationBlockEntity;
import tactcraft.mod.radio.JammerBlockEntity;
import tactcraft.mod.radio.RadioDeviceBlockEntity;
import tactcraft.mod.radio.RepeaterBlockEntity;
import tactcraft.mod.walkie.Band;
import tactcraft.mod.walkie.WalkieSettings;
import tactcraft.mod.walkie.Walkies;

/** Each test has its own batch: radios so close together disturb each other even on distant channels. */
@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class RadioStationTests {
    private RadioStationTests() { }

    /** Places a device with mains behind it. */
    @SuppressWarnings("unchecked")
    private static <T extends BlockEntity> T place(GameTestHelper test, Block block, BlockPos at) {
        test.setBlock(at, block);
        BlockPos pos = test.absolutePos(at);
        TestPower.connect(test.getLevel(), pos, Direction.NORTH, pos);
        return (T) test.getLevel().getBlockEntity(pos);
    }

    private static void antenna(GameTestHelper test, RadioDeviceBlockEntity radio, int socket, Block antenna, BlockPos at) {
        test.setBlock(at, antenna);
        radio.connectAntenna(socket, test.absolutePos(at));
    }

    private static ServerPlayer player(GameTestHelper test, double x, double z, ItemStack radio, WalkieSettings settings) {
        ServerPlayer player = test.makeMockServerPlayerInLevel();
        Vec3 at = test.absoluteVec(new Vec3(x, 2, z));
        player.moveTo(at.x, at.y, at.z);
        if (settings != null) {
            radio.set(Registry.WALKIE.get(), settings);
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, radio);
        return player;
    }

    private static void leave(ServerPlayer... players) {
        for (ServerPlayer player : players) {
            player.stopUsingItem();
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.moveTo(player.getX(), 300, player.getZ());
        }
    }

    private static void talk(ServerPlayer player) {
        player.gameMode.useItem(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
    }

    private static void use(ServerPlayer player, BlockEntity on) {
        BlockPos pos = on.getBlockPos();
        player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }

    private static boolean hears(ServerPlayer listener, ServerPlayer speaker, Band band, BlockPos station) {
        return Walkies.listeners(speaker.getUUID()).contains(new Walkies.Listener(listener.getUUID(), band, station));
    }

    /** Types a line at the serial port of a device. What it answers goes to the computer; this only shows that it obeys. */
    static void type(RadioDeviceBlockEntity device, String line) {
        List<SerialEvent> events = new ArrayList<>();
        for (byte b : (line + "\r").getBytes(StandardCharsets.US_ASCII)) {
            events.add(SerialEvent.data(0, b, 12, SerialEvent.FORMAT_8N1));
        }
        device.receive(0, events);
    }

    /** Whoever stands near a base station hears it, and may talk through it. */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "baseStationTalksAndListens")
    public static void baseStationTalksAndListens(GameTestHelper test) {
        BaseStationBlockEntity station = place(test, Registry.BASE_STATION.get(), new BlockPos(2, 1, 2));
        antenna(test, station, 0, Registry.ANTENNA_WIRE.get(), new BlockPos(4, 1, 0));
        station.tune(Band.CB, new WalkieSettings(true, 11, 7, 1));
        ServerPlayer near = player(test, 1.5, 0.5, ItemStack.EMPTY, null),
                other = player(test, 4.5, 4.5, Registry.WALKIE_CB.toStack(), new WalkieSettings(true, 11, 7, 1));
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(station.state().on(), "station is off"))
                .thenExecute(() -> talk(other))
                .thenWaitUntil(() -> {
                    RadioPayload state = station.state();
                    test.assertTrue(state.open() && state.quality() > 90, "station: " + state);
                    test.assertTrue(hears(near, other, Band.CB, station.getBlockPos()), "nobody hears the station");
                    test.assertFalse(hears(other, other, Band.CB, station.getBlockPos()), "the speaker hears an echo");
                })
                .thenExecute(other::releaseUsingItem)
                .thenIdle(5)
                // The ether has a thread of its own, and ticks of a test server have no pauses: hold the key until the wave is there.
                .thenWaitUntil(() -> {
                    use(near, station);
                    test.assertTrue(station.state().talking(), "station does not talk");
                    test.assertTrue(hears(other, near, Band.CB, null), "the walkie-talkie does not hear the station");
                })
                .thenIdle(12)
                .thenExecute(() -> {
                    test.assertFalse(station.state().talking(), "the key stays pressed");
                    leave(near, other);
                })
                .thenSucceed();
    }

    /** A repeater hears its input and sends it on its output, and a computer sets it up. */
    @GameTest(template = "empty", timeoutTicks = 500, batch = "repeaterCarriesSpeech")
    public static void repeaterCarriesSpeech(GameTestHelper test) {
        RepeaterBlockEntity repeater = place(test, Registry.REPEATER.get(), new BlockPos(2, 1, 2));
        antenna(test, repeater, 0, Registry.ANTENNA_WHIP.get(), new BlockPos(4, 1, 0));
        antenna(test, repeater, 1, Registry.ANTENNA_WHIP.get(), new BlockPos(0, 1, 0));
        ServerPlayer a = player(test, 0.5, 4.5, Registry.WALKIE_UHF.toStack(), new WalkieSettings(true, 346, 5, 1, true)),
                b = player(test, 4.5, 4.5, Registry.WALKIE_UHF.toStack(), new WalkieSettings(true, 346, 5, 1, true));
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(repeater.repeater().isWorking(), "repeater is off"))
                .thenExecute(() -> {
                    type(repeater, "FREQ 431");
                    test.assertTrue(repeater.repeater().settings().band() == Band.VHF, "accepts a frequency without an input");
                    type(repeater, "freq 438.65");
                    type(repeater, "TOT 10");
                    var s = repeater.repeater().settings();
                    test.assertTrue(s.band() == Band.UHF && s.channel() == 346 && s.timeout() == 10, "settings: " + s);
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    test.assertFalse(repeater.repeater().isSending(), "sends without a signal");
                    talk(a);
                })
                .thenIdle(15)
                // The air is worked out on another thread, and the ticks of a test do not wait for it.
                .thenWaitUntil(() -> {
                    test.assertTrue(repeater.repeater().isSending(), "does not send, signal " + repeater.repeater().signal());
                    test.assertTrue(hears(b, a, Band.UHF, null), "b: " + Walkies.state(b, Band.UHF));
                })
                .thenExecute(() -> type(repeater, "OFF"))
                .thenIdle(10)
                .thenWaitUntil(() -> test.assertFalse(hears(b, a, Band.UHF, null), "heard without the repeater"))
                .thenExecute(() -> type(repeater, "ON"))
                .thenIdle(15)
                .thenWaitUntil(() -> test.assertTrue(hears(b, a, Band.UHF, null), "does not come back"))
                .thenExecute(a::releaseUsingItem)
                .thenIdle(25)
                .thenExecute(() -> {
                    test.assertFalse(repeater.repeater().isSending(), "stays on the air, signal " + repeater.repeater().signal() + ", speaks " + a.isUsingItem());
                    leave(a, b);
                })
                .thenSucceed();
    }

    /** The air does not ask who sends: walkie-talkies, the analyser and a repeater all play the packets of a modem. */
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "packetsAreHeardOnVoiceSets")
    public static void packetsAreHeardOnVoiceSets(GameTestHelper test) {
        test.setBlock(new BlockPos(2, 1, 3), Registry.RADIO_MODEM.get());
        RadioModemBlockEntity modem = test.getBlockEntity(new BlockPos(2, 1, 3));
        antenna(test, modem, 0, Registry.ANTENNA_WHIP.get(), new BlockPos(0, 1, 4));
        RepeaterBlockEntity repeater = place(test, Registry.REPEATER.get(), new BlockPos(3, 1, 2));
        if (TestPower.exists()) {
            TestPower.plugIn(test.getLevel(), repeater.getBlockPos(), Direction.NORTH, 1, modem.getBlockPos());
        }
        antenna(test, repeater, 0, Registry.ANTENNA_WHIP.get(), new BlockPos(4, 1, 0));
        antenna(test, repeater, 1, Registry.ANTENNA_WHIP.get(), new BlockPos(0, 1, 0));  // the generator is in the other corner
        int output = Band.VHF.channelAt(145.6), input = Band.VHF.channelAt(145);
        ServerPlayer direct = player(test, 2.5, 0.5, Registry.WALKIE_VHF.toStack(), new WalkieSettings(true, input, 5, 1)),
                far = player(test, 2.5, 4.5, Registry.WALKIE_VHF.toStack(), new WalkieSettings(true, output, 5, 1));
        String text = "the quick brown fox ".repeat(8);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(repeater.repeater().isWorking()
                        && !modem.getBlockState().toString().contains("lamps=off"), "repeater or modem is off"))
                .thenExecute(() -> {
                    type(repeater, "FREQ 145.6");
                    type(modem, "MYCALL UT1ABC");
                    type(modem, "FREQUENCY 145");
                    type(modem, "CONVERSE");
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    test.assertFalse(Walkies.state(direct, Band.VHF).open(), "opens without a signal");
                    for (int i = 0; i < 4; i++) {
                        type(modem, text);
                    }
                })
                .thenWaitUntil(() -> {
                    RadioPayload near = Walkies.state(direct, Band.VHF), relayed = Walkies.state(far, Band.VHF);
                    test.assertTrue(near.open() && near.tones() && near.quality() > 90, "direct: " + near);
                    test.assertTrue(relayed.open() && relayed.tones() && relayed.quality() > 50, "through the repeater: " + relayed);
                })
                .thenWaitUntil(() -> test.assertFalse(Walkies.state(direct, Band.VHF).open(), "the packets do not end"))
                .thenExecute(() -> {
                    type(modem, "\u0003BAUD 9600");
                    type(modem, "CONVERSE");
                    for (int i = 0; i < 4; i++) {
                        type(modem, text);
                    }
                })
                .thenWaitUntil(() -> {
                    RadioPayload near = Walkies.state(direct, Band.VHF);
                    test.assertTrue(near.open() && !near.tones() && near.quality() == 0, "9600 bit/s has to hiss: " + near);
                })
                .thenExecute(() -> leave(direct, far))
                .thenSucceed();
    }

    /** Clicks the front of a device that faces north, at a place in pixels. */
    private static void clickFront(ServerPlayer player, BlockEntity device, double x, double y) {
        BlockPos pos = device.getBlockPos();
        player.gameMode.useItemOn(player, player.level(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(new Vec3(pos.getX() + x / 16, pos.getY() + y / 16, pos.getZ() + 0.1), Direction.NORTH, pos, false));
    }

    /** Sneaking belongs to the cord of VoltCraft, so everything a device can do works without it and leaves the cord in. */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "devicesOnTheMainsCanBeSetUp")
    public static void devicesOnTheMainsCanBeSetUp(GameTestHelper test) {
        JammerBlockEntity jammer = place(test, Registry.JAMMER.get(), new BlockPos(2, 1, 2));
        ServerPlayer player = player(test, 2.5, 0.5, ItemStack.EMPTY, null);
        jammer.tune(Band.UHF, new WalkieSettings(false, 300, 1, 0));
        clickFront(player, jammer, 4.3, 2.8);
        test.assertTrue(jammer.settings().on(), "the power button does not switch it on");
        clickFront(player, jammer, 10, 3);
        test.assertTrue(jammer.settings().on(), "a click for the panel switches it off");
        clickFront(player, jammer, 4.3, 2.8);
        test.assertFalse(jammer.settings().on(), "the power button does not switch it off");

        test.setBlock(new BlockPos(2, 1, 2), Registry.REPEATER.get());
        RepeaterBlockEntity repeater = test.getBlockEntity(new BlockPos(2, 1, 2));
        clickFront(player, repeater, 6, 5);
        test.assertTrue(repeater.repeater().settings().on(), "a click for the state switches it off");
        clickFront(player, repeater, 10.3, 9.4);
        test.assertFalse(repeater.repeater().settings().on(), "the lamp is no switch");

        test.setBlock(new BlockPos(2, 1, 2), Registry.BASE_STATION.get());
        BaseStationBlockEntity station = test.getBlockEntity(new BlockPos(2, 1, 2));
        station.tune(Band.UHF, new WalkieSettings(true, 300, 5, 5));
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(station.state().on(), "station is off"))
                .thenExecute(() -> clickFront(player, station, 5, 3.4))
                .thenIdle(3)
                .thenExecute(() -> {
                    test.assertFalse(station.state().talking(), "the display talks");
                    clickFront(player, station, 10, 2);
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    test.assertTrue(station.state().talking(), "the station does not talk");
                    BlockPos pos = station.getBlockPos();
                    if (TestPower.exists()) {
                        test.assertTrue(pos.equals(TestPower.plugged(test.getLevel(), pos, Direction.NORTH, 0)), "the cord is out");
                    }
                    leave(player);
                })
                .thenSucceed();
    }

    /** The button at the front of a modem cuts its power, also after the world was loaded again. */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "modemsHaveAPowerButton")
    public static void modemsHaveAPowerButton(GameTestHelper test) {
        BlockPos first = new BlockPos(2, 1, 2), second = new BlockPos(3, 1, 2);
        RadioModemBlockEntity radio = place(test, Registry.RADIO_MODEM.get(), first);
        var telephone = (tactcraft.mod.telephone.PhoneModemBlockEntity) place(test, Registry.PHONE_MODEM.get(), second);
        if (TestPower.exists()) {
            TestPower.connect(test.getLevel(), radio.getBlockPos(), Direction.NORTH, radio.getBlockPos());
            TestPower.plugIn(test.getLevel(), radio.getBlockPos(), Direction.NORTH, 1, telephone.getBlockPos());
        }
        ServerPlayer player = player(test, 2.5, 0.5, ItemStack.EMPTY, null);
        test.startSequence()
                .thenWaitUntil(() -> modems(test, first, second, true))
                .thenExecute(() -> {
                    clickFront(player, radio, 4, 1.9);  // beside the button it only tells how it is
                    clickFront(player, telephone, 4, 1.9);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    modems(test, first, second, true);
                    clickFront(player, radio, 12.6, 1.9);
                    clickFront(player, telephone, 12.3, 1.9);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    modems(test, first, second, false);
                    var tag = radio.saveWithoutMetadata(test.getLevel().registryAccess());
                    test.assertTrue(tag.getBoolean("switched_off"), "the radio modem forgets its button");
                    test.assertTrue(telephone.saveWithoutMetadata(test.getLevel().registryAccess()).getBoolean("switched_off"), "the telephone modem forgets its button");
                    clickFront(player, radio, 12.6, 1.9);
                    clickFront(player, telephone, 12.3, 1.9);
                })
                .thenWaitUntil(() -> modems(test, first, second, true))
                .thenExecute(() -> leave(player))
                .thenSucceed();
    }

    private static void modems(GameTestHelper test, BlockPos radio, BlockPos telephone, boolean on) {
        test.assertTrue(test.getBlockState(radio).toString().contains("lamps=off") != on, "the radio modem is " + (on ? "off" : "on"));
        test.assertTrue(test.getBlockState(telephone).toString().contains("on=" + on), "the telephone modem is " + (on ? "off" : "on"));
    }

    /** What one points at is what one gets, and the other button of the mouse finds the signal next to it. */
    @GameTest(template = "empty", batch = "analyzerFindsTheExactFrequency")
    public static void analyzerFindsTheExactFrequency(GameTestHelper test) {
        byte[] levels = new byte[160];
        java.util.Arrays.fill(levels, (byte) -60);
        levels[79] = levels[80] = 0;  // 145.000 lies between two steps
        var line = new tactcraft.mod.network.SpectrumPayload(BlockPos.ZERO, 144, 146, 0, levels);
        for (int x = 158; x <= 161; x++) {
            near(test, line.signalNear((x + 0.5) / 320), 145);
        }
        near(test, line.signalNear(0.51), 145);
        near(test, line.at(0.5), 145);
        for (int channel = 0; channel < 160; channel++) {  // each can be hit with a screen of 320 pixels
            double wanted = 144 + channel * 0.0125;
            boolean hit = false;
            for (int x = 0; x < 320; x++) {
                hit |= Math.abs(line.at((x + 0.5) / 320) - wanted) < 1e-6;
            }
            test.assertTrue(hit, "no pixel for " + wanted);
        }
        test.succeed();
    }

    private static void near(GameTestHelper test, double mhz, double wanted) { test.assertTrue(Math.abs(mhz - wanted) < 1e-6, mhz + " instead of " + wanted); }

    /** Noise covers a channel, and the analyser shows where it is. */
    @GameTest(template = "empty", timeoutTicks = 500, batch = "jammerCoversAChannelAndTheAnalyzerShowsIt")
    public static void jammerCoversAChannelAndTheAnalyzerShowsIt(GameTestHelper test) {
        JammerBlockEntity jammer = place(test, Registry.JAMMER.get(), new BlockPos(3, 1, 2));
        test.setBlock(new BlockPos(2, 1, 3), Registry.ANALYZER.get());
        AnalyzerBlockEntity analyzer = test.getBlockEntity(new BlockPos(2, 1, 3));
        if (TestPower.exists()) {
            TestPower.plugIn(test.getLevel(), jammer.getBlockPos(), Direction.NORTH, 1, analyzer.getBlockPos());
        }
        antenna(test, jammer, 0, Registry.ANTENNA_WHIP.get(), new BlockPos(1, 1, 4));
        // The channel of this test is far from those of the others.
        WalkieSettings channel = new WalkieSettings(true, 20, 5, 1);
        ServerPlayer a = player(test, 0.5, 4.5, Registry.WALKIE_UHF.toStack(), channel),
                b = player(test, 4.5, 0.5, Registry.WALKIE_UHF.toStack(), channel);
        jammer.tune(Band.UHF, new WalkieSettings(false, 20, 10, 0));
        analyzer.tune(Band.UHF.mhz(20), 1);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(analyzer.line() != null, "analyser is dark"))
                .thenExecute(() -> talk(a))
                .thenIdle(15)
                .thenWaitUntil(() -> test.assertTrue(Walkies.state(b, Band.UHF).quality() > 90, "b: " + Walkies.state(b, Band.UHF)))
                .thenExecute(() -> jammer.tune(Band.UHF, new WalkieSettings(true, 20, 10, 0)))
                .thenIdle(20)
                .thenWaitUntil(() -> test.assertTrue(Walkies.state(b, Band.UHF).quality() < 50, "jammed b: " + Walkies.state(b, Band.UHF)))
                .thenExecute(a::releaseUsingItem)
                .thenIdle(15)
                .thenExecute(() -> {
                    float[] dbm = analyzer.line().dbm();
                    int best = 0;
                    for (int i = 0; i < dbm.length; i++) {
                        best = dbm[i] > dbm[best] ? i : best;
                    }
                    test.assertTrue(Math.abs(best - 80) <= 3 && dbm[best] > dbm[20] + 40, "peak at " + best + ": " + dbm[best] + " / " + dbm[20]);
                    leave(a, b);
                    jammer.tune(Band.UHF, new WalkieSettings(false, 20, 10, 0));
                })
                .thenSucceed();
    }
}
