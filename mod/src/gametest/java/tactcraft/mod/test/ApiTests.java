package tactcraft.mod.test;

import static tactcraft.mod.test.ComputerTests.click;
import static tactcraft.mod.test.ComputerTests.enter;
import static tactcraft.mod.test.ComputerTests.leave;
import static tactcraft.mod.test.ComputerTests.see;
import static tactcraft.mod.test.ComputerTests.type;
import static tactcraft.mod.test.PhoneTests.hold;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import tactcraft.api.CallEvent;
import tactcraft.api.ComputerEvent;
import tactcraft.api.EthernetSockets.Link;
import tactcraft.api.PayphoneEvent;
import tactcraft.api.SmsEvent;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.computer.Seats;

/** What other mods see. Tests of telephones look here for their events too. */
@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = TactCraft.ID)
public final class ApiTests {
    /** By line, subscriber who sends, or computer. */
    private static final Map<UUID, List<Event>> EVENTS = new HashMap<>();
    /** Lines that may not call, and subscribers whose next message has to wait. */
    static final Set<UUID> REFUSED = new HashSet<>();
    static final Set<UUID> FREE = new HashSet<>();

    /** All events of one line, subscriber or computer. */
    static List<Event> events(UUID id) { return EVENTS.computeIfAbsent(id, i -> new ArrayList<>()); }

    /** Whether there was one call, from the first word to the end. */
    static void sawOneCall(GameTestHelper test, UUID line, CallEvent.Kind kind, ServerPlayer player) {
        List<Event> events = events(line);
        test.assertTrue(events.getFirst() instanceof CallEvent.Connected && events.getLast() instanceof CallEvent.Ended
                && events.stream().filter(e -> !(e instanceof CallEvent.Continues)).count() == 2, "events: " + events);
        CallEvent first = (CallEvent) events.getFirst();
        test.assertTrue(first.caller().kind() == kind && player.getUUID().equals(first.caller().player()), "caller: " + first.caller());
        test.assertTrue(events.stream().allMatch(e -> ((CallEvent) e).call().equals(first.call())), "one name");
        int ticks = ((CallEvent.Ended) events.getLast()).ticks();
        test.assertTrue(events.size() - 2 == ticks / 20, ticks + " ticks: " + events);
    }

    private static void remember(CallEvent event) { events(event.caller().line()).add(event); }

    /**
     * Ticks of a test server have no pauses, so they can outrun the threads of the radio and the computers and lose what in a real game
     * arrives in time.
     */
    @SubscribeEvent
    static void onTick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        if (event.getServer() instanceof net.minecraft.gametest.framework.GameTestServer) {
            tactcraft.mod.radio.Airwaves.awaitWork();
            tactcraft.mod.computer.ComputerManager.get().active().stream().map(tactcraft.mod.block.ComputerHost::running)
                    .filter(java.util.Objects::nonNull).forEach(tactcraft.emulator.RunningComputer::awaitTick);
        }
    }

    @SubscribeEvent
    static void onCall(CallEvent.Connected event) {
        remember(event);
        if (REFUSED.contains(event.caller().line())) {
            event.refuse(Component.literal("Pay first"));
        }
    }

    @SubscribeEvent
    static void onSecond(CallEvent.Continues event) { remember(event); }

    @SubscribeEvent
    static void onEnd(CallEvent.Ended event) { remember(event); }

    @SubscribeEvent
    static void onMessage(SmsEvent event) {
        if (event.sender() != null) {
            events(event.message()).add(event);
            events(event.sender()).add(event);
            event.setCanceled(REFUSED.remove(event.sender()));
        }
    }

    @SubscribeEvent
    static void onPayphone(PayphoneEvent event) { event.setFree(FREE.contains(event.line())); }

    @SubscribeEvent
    static void onStarted(ComputerEvent.Started event) { events(event.computer()).add(event); }

    @SubscribeEvent
    static void onStopped(ComputerEvent.Stopped event) { events(event.computer()).add(event); }

    @SubscribeEvent
    static void onSeated(ComputerEvent.Seated event) { events(event.computer()).add(event); }

    @SubscribeEvent
    static void onLeft(ComputerEvent.Left event) { events(event.computer()).add(event); }

    private static ForeignDevice place(ServerLevel level, BlockPos pos) {
        level.setBlockAndUpdate(pos, ForeignDevice.block.defaultBlockState());
        return (ForeignDevice) level.getBlockEntity(pos);
    }

    /** COMM on a computer talks to a device of another mod. */
    @GameTest(template = "empty", timeoutTicks = 12_000)
    public static void foreignDeviceHasASerialPort(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = test.absolutePos(ComputerTests.POS);
        ServerPlayer player = enter(test);
        PcCaseBlockEntity pc = PhoneTests.computer(player, at, Registry.FLOPPY_COMM);
        ForeignDevice device = place(level, at.west());
        test.assertFalse(device.serialSocket().isConnected(), "no cable yet");
        hold(player, Registry.SERIAL_CABLE);
        click(player, at.west(), Direction.SOUTH, 0.2);
        click(player, at, Direction.SOUTH, 0.2);
        test.assertTrue(player.getMainHandItem().isEmpty() && device.serialSocket().isConnected(), "no cable");
        CompoundTag saved = device.saveWithoutMetadata(level.registryAccess());
        device.loadWithComponents(saved, level.registryAccess());
        test.assertTrue(device.serialSocket().isConnected(), "the cable is not saved");

        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(pc.mains().isPresent(), "no power"))
                .thenExecute(() -> {
                    test.assertFalse(device.serialSocket().isComputerReady(), "it is off");
                    pc.togglePower(player);
                })
                .thenWaitUntil(() -> see(test, pc, "Press any key"))
                .thenExecute(() -> type(pc, 0x01, 0x81))
                .thenWaitUntil(() -> see(test, pc, "A:\\>"))
                .thenExecute(() -> PhoneTests.startSecondDrive(pc, "comm"))
                .thenWaitUntil(() -> test.assertTrue(device.serialSocket().isComputerReady(), "COMM has not opened the port"))
                .thenIdle(40)
                .thenExecute(() -> type(pc, "status\r"))
                .thenWaitUntil(() -> test.assertTrue(device.heard.toString().contains("status\r"), "heard: " + device.heard))
                .thenExecute(() -> device.serialSocket().send("all doors are shut\r\n".getBytes(StandardCharsets.US_ASCII)))
                .thenWaitUntil(() -> see(test, pc, "all doors are shut"))
                .thenExecute(() -> {
                    device.ready = false;
                    device.heard.setLength(0);
                    type(pc, "x");
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    test.assertTrue(device.heard.isEmpty(), "it does not listen");
                    hold(player, Registry.SCREWDRIVER);
                    click(player, at.west(), Direction.SOUTH, 0.2);
                    test.assertTrue(!device.serialSocket().isConnected() && pc.serial().cable(pc.serial().free()) == null
                            && player.getInventory().countItem(Registry.SERIAL_CABLE.get()) == 1, "the cable comes off at both ends");
                    leave(test, player);
                })
                .thenSucceed();
    }

    private static ForeignShop shop(ServerLevel level, BlockPos pos) {
        level.setBlockAndUpdate(pos, ForeignShop.block.defaultBlockState());
        return (ForeignShop) level.getBlockEntity(pos);
    }

    private static void cable(GameTestHelper test, ServerPlayer player, BlockPos from, BlockPos to) {
        hold(player, Registry.SERIAL_CABLE);
        click(player, from, Direction.SOUTH, 0.2);
        click(player, to, Direction.SOUTH, 0.2);
        test.assertTrue(player.getMainHandItem().isEmpty(), "no serial cable");
    }

    private static net.minecraft.gametest.framework.GameTestSequence comm(GameTestHelper test, ServerPlayer player, PcCaseBlockEntity pc) {
        return test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(pc.mains().isPresent(), "no power"))
                .thenExecute(() -> pc.togglePower(player))
                .thenWaitUntil(() -> see(test, pc, "Press any key"))
                .thenExecute(() -> type(pc, 0x01, 0x81))
                .thenWaitUntil(() -> see(test, pc, "A:\\>"))
                .thenExecute(() -> PhoneTests.startSecondDrive(pc, "comm"))
                .thenWaitUntil(() -> see(test, pc, "Alt+R receive file"));
    }

    /** The mod puts the sockets on the back of a block, next to each other, whatever way it looks. */
    @GameTest(template = "empty")
    public static void socketsFindTheirPlace(GameTestHelper test) {
        ForeignShop shop = shop(test.getLevel(), test.absolutePos(ComputerTests.POS));
        var serial = shop.serialSocket().place();
        var network = shop.ethernetSockets().places();
        test.assertTrue(network.size() == 2 && serial.z() > 16 && serial.z() < 16.5 && serial.y() == 3 && network.get(0).y() == 3, "places: " + serial + network);
        test.assertTrue(serial.x() > network.get(0).x() + 1.7 && network.get(0).x() > network.get(1).x() + 1.3, "in a row: " + serial + network);
        test.assertTrue(Math.abs(serial.x() + 1.1 + network.get(1).x() - 0.65 - 16) < 0.01, "in the middle");
        test.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 12_000)
    public static void foreignTextAtACable(GameTestHelper test) {
        BlockPos at = test.absolutePos(ComputerTests.POS);
        ServerPlayer player = enter(test);
        PcCaseBlockEntity pc = PhoneTests.computer(player, at, Registry.FLOPPY_COMM);
        ForeignShop shop = shop(test.getLevel(), at.west());
        cable(test, player, at.west(), at);
        comm(test, player, pc)
                .thenIdle(20)
                .thenExecute(() -> type(pc, "5 iron\r"))
                .thenWaitUntil(() -> see(test, pc, "Welcome to the shop"))
                .thenWaitUntil(() -> see(test, pc, "Ordered: 5 iron"))
                .thenExecute(() -> {
                    test.assertTrue(shop.heard.equals(List.of("+CABLE null", "5 iron")), "heard: " + shop.heard);
                    hold(player, Registry.SCREWDRIVER);
                    click(player, at.west(), Direction.SOUTH, 0.2);
                    test.assertTrue(shop.heard.getLast().equals("-") && !((tactcraft.api.TextSocket) shop.serialSocket()).isBusy(), "nobody is there any more");
                    leave(test, player);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 12_000)
    public static void foreignTextOnTheTelephone(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = test.absolutePos(ComputerTests.POS), upper = at.above(2), top = at.above(4);
        ServerPlayer player = enter(test);
        PcCaseBlockEntity pbx = PhoneTests.computer(player, at, Registry.FLOPPY_PBX), pc = PhoneTests.computer(player, upper, Registry.FLOPPY_COMM);
        ForeignShop shop = shop(level, top);
        var exchange = PhoneTests.exchange(player, at.west());
        var calling = PhoneTests.modem(player, upper.west(), exchange, 0);
        var answering = PhoneTests.modem(player, top.west(), exchange, 1);
        if (TestPower.exists()) {
            TestPower.unplug(level, at, Direction.NORTH, 1);
            TestPower.plugIn(level, at, Direction.NORTH, 1, exchange.getBlockPos());
            TestPower.unplug(level, upper, Direction.NORTH, 1);
            TestPower.plugIn(level, upper, Direction.NORTH, 1, calling.getBlockPos());
            TestPower.connect(level, top, Direction.NORTH, answering.getBlockPos());
        }
        cable(test, player, exchange.getBlockPos(), at);
        cable(test, player, calling.getBlockPos(), upper);
        cable(test, player, answering.getBlockPos(), top);
        ArchiveTests.start(test, player, pbx, "pbx");
        comm(test, player, pc)
                .thenWaitUntil(() -> see(test, pbx, "The exchange is ready"))
                .thenIdle(120)  // the shop prepares its modem
                .thenExecute(() -> type(pc, "atdt102\r"))
                .thenWaitUntil(() -> see(test, pc, "Welcome to the shop"))
                .thenExecute(() -> type(pc, "5 iron\r"))
                .thenWaitUntil(() -> see(test, pc, "Ordered: 5 iron"))
                .thenExecute(() -> type(pc, "bye\r"))
                .thenWaitUntil(() -> see(test, pc, "Come again"))
                .thenWaitUntil(() -> see(test, pc, "NO CARRIER"))
                .thenExecute(() -> {
                    test.assertTrue(shop.heard.equals(List.of("+TELEPHONE null", "5 iron", "bye")) && !answering.hasCarrier(), "heard: " + shop.heard);
                    leave(test, player);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 12_000)
    public static void foreignTextOnTheAir(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = test.absolutePos(ComputerTests.POS), upper = at.above(2);
        ServerPlayer player = enter(test);
        PcCaseBlockEntity pc = PhoneTests.computer(player, at, Registry.FLOPPY_COMM);
        ForeignShop shop = shop(level, upper);
        for (BlockPos host : new BlockPos[] {at, upper}) {
            BlockPos box = host.west(), antenna = host.west(2);
            level.setBlockAndUpdate(box, Registry.RADIO_MODEM.get().defaultBlockState());
            level.setBlockAndUpdate(antenna, Registry.ANTENNA_WHIP.get().defaultBlockState());
            if (TestPower.exists()) {
                if (host.equals(at)) {
                    TestPower.unplug(level, at, Direction.NORTH, 1);
                    TestPower.plugIn(level, host, Direction.NORTH, 1, box);
                } else {
                    TestPower.connect(level, upper, Direction.NORTH, box);
                }
            }
            cable(test, player, box, host);
            hold(player, Registry.COAX_CABLE);
            click(player, antenna, Direction.UP, 0.2);
            click(player, box, Direction.UP, 0.2);
        }
        comm(test, player, pc)
                .thenExecute(() -> type(pc, "mycall ivan\r"))
                .thenWaitUntil(() -> see(test, pc, "OK"))
                .thenExecute(() -> type(pc, "converse\r"))
                .thenWaitUntil(() -> see(test, pc, "goes on the air"))
                .thenIdle(120)
                .thenExecute(() -> type(pc, "shop 5 iron\r"))
                .thenWaitUntil(() -> see(test, pc, "SHOP>IVAN:Ordered: 5 iron"))
                .thenExecute(() -> {
                    test.assertTrue(shop.heard.equals(List.of("+RADIO IVAN", "5 iron")), "heard: " + shop.heard);
                    leave(test, player);
                })
                .thenSucceed();
    }

    private static void socket(ServerPlayer player, BlockPos pos, double x) { click(player, pos, Direction.SOUTH, 16 - x, ForeignDevice.HEIGHT); }

    /** Two devices of another mod on a hub. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void foreignDevicesHaveNetworkSockets(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = test.absolutePos(ComputerTests.POS), box = at.west();
        ServerPlayer player = enter(test);
        ForeignDevice a = place(level, at), b = place(level, at.above());
        level.setBlockAndUpdate(box, Registry.NETWORK_HUB.get().defaultBlockState());
        TestPower.connect(level, box, Direction.NORTH, box);
        double[] sockets = {ForeignDevice.FIRST_X, ForeignDevice.SECOND_X};
        for (int i = 0; i < 2; i++) {
            hold(player, Registry.NETWORK_UTP_CABLE);
            socket(player, at, sockets[i]);
            NetworkTests.socket(player, box, i);
            test.assertTrue(player.getMainHandItem().isEmpty(), "no cable " + i);
        }
        hold(player, Registry.NETWORK_UTP_CABLE);
        NetworkTests.socket(player, box, 2);
        socket(player, at.above(), ForeignDevice.SECOND_X);
        test.assertTrue(b.ethernetSockets().link(0) == Link.NO_CABLE && b.ethernetSockets().link(1) != Link.NO_CABLE, "the socket that was clicked");
        byte[] frame = new byte[60];
        frame[59] = 7;

        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(b.ethernetSockets().link(1) == Link.GOOD, "link: " + b.ethernetSockets().link(1)))
                .thenExecute(() -> {
                    test.assertTrue(a.ethernetSockets().areJoined(0, 1) && !b.ethernetSockets().areJoined(0, 1), "same network");
                    b.ethernetSockets().send(1, List.of(frame));
                    b.ethernetSockets().send(0, List.of(frame));
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    test.assertTrue(a.frames.size() == 2 && a.frames.getFirst()[59] == 7 && b.frames.isEmpty(), "frames: " + a.frames.size());
                    test.assertTrue(a.ethernetSockets().bytesReceived(0) == 60 && a.ethernetSockets().bytesReceived(1) == 60
                            && b.ethernetSockets().bytesSent(1) == 60 && b.ethernetSockets().bytesSent(0) == 0, "counters");
                    b.ethernetSockets().send(1, java.util.Collections.nCopies(60, new byte[1514]));
                    test.assertTrue(b.ethernetSockets().bytesSent(1) == 60, "more than ten megabits");
                    CompoundTag saved = b.saveWithoutMetadata(level.registryAccess());
                    b.loadWithComponents(saved, level.registryAccess());
                    test.assertTrue(b.ethernetSockets().bytesSent(1) == 60, "counters are not saved");
                    hold(player, Registry.SCREWDRIVER);
                    socket(player, at, ForeignDevice.FIRST_X);
                    test.assertTrue(a.ethernetSockets().link(0) == Link.NO_CABLE && a.ethernetSockets().link(1) == Link.GOOD
                            && player.getInventory().countItem(Registry.NETWORK_UTP_CABLE.get()) == 1, "taken out");
                    level.setBlockAndUpdate(at.above(), Blocks.AIR.defaultBlockState());
                    test.assertItemEntityPresent(Registry.NETWORK_UTP_CABLE.get());
                    leave(test, player);
                })
                .thenSucceed();
    }

    private static byte[] frame(int to, int from, int size) {
        byte[] frame = new byte[size];
        frame[0] = (byte) (to < 0 ? 0xFF : 2);
        frame[5] = (byte) to;
        frame[6] = 2;
        frame[11] = (byte) from;
        return frame;
    }

    /** Two switches with two cables between them: frames go one way only, and each socket has its own ten megabits. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void switchesSendFramesWhereTheyBelong(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = test.absolutePos(ComputerTests.POS), first = at.west(), second = first.above(2);
        ServerPlayer player = enter(test);
        ForeignDevice a = place(level, at), b = place(level, at.above()), c = place(level, at.above(2));
        for (BlockPos box : new BlockPos[] {first, second}) {
            level.setBlockAndUpdate(box, Registry.NETWORK_SWITCH.get().defaultBlockState());
            TestPower.connect(level, box, Direction.NORTH, box);
        }
        // a and b at the first switch, the last socket of all; c and a again at the second
        BlockPos[] devices = {at, at.above(), at.above(2), at.above()}, boxes = {first, first, second, second};
        int[] ports = {0, 7, 3, 4};
        double[] sockets = {ForeignDevice.FIRST_X, ForeignDevice.FIRST_X, ForeignDevice.FIRST_X, ForeignDevice.SECOND_X};
        for (int i = 0; i < 4; i++) {
            hold(player, Registry.NETWORK_UTP_CABLE);
            socket(player, devices[i], sockets[i]);
            NetworkTests.socket(player, boxes[i], ports[i]);
            test.assertTrue(player.getMainHandItem().isEmpty(), "no cable " + i);
        }
        for (int port = 1; port <= 2; port++) {
            hold(player, Registry.NETWORK_UTP_CABLE);
            NetworkTests.socket(player, first, port);
            NetworkTests.socket(player, second, port);
            test.assertTrue(player.getMainHandItem().isEmpty(), "no cable between switches");
        }
        var pairs = tactcraft.mod.ethernet.TwistedPairs.of(level);
        var spare = new tactcraft.mod.ethernet.Coax.Node[2][2];
        for (int i = 0; i < 4; i++) {
            spare[i / 2][i % 2] = new tactcraft.mod.ethernet.Coax.Node(i / 2 == 0 ? first : second, 1 + i % 2);
        }
        int full = 1514 * 40;
        List<byte[]> many = java.util.Collections.nCopies(40, frame(3, 1, 1514));
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(a.ethernetSockets().link(0) == Link.GOOD && c.ethernetSockets().link(0) == Link.GOOD
                        && a.ethernetSockets().areJoined(0, 0) && b.ethernetSockets().areJoined(0, 1), "links"))
                .thenExecute(() -> {
                    test.assertTrue(pairs.computers(new tactcraft.mod.ethernet.Coax.Node(at, 0)) == 4, "computers");
                    int ways = 0;
                    for (int i = 0; i < 2; i++) {
                        ways += pairs.forwards(spare[0][i]) && pairs.forwards(spare[1][i]) ? 1 : 0;
                    }
                    test.assertTrue(ways == 1, "ways between the switches: " + ways);
                    c.ethernetSockets().send(0, List.of(frame(-1, 3, 60)));
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    test.assertTrue(a.frames.size() == 1 && b.frames.size() == 2 && c.frames.isEmpty(), "for all, exactly once");
                    a.ethernetSockets().send(0, List.of(frame(3, 1, 60)));
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    test.assertTrue(c.frames.size() == 1 && b.frames.size() == 2, "only for its receiver");
                    // Two pairs talk at full speed, which a hub could not carry; b sends to its own other socket
                    b.ethernetSockets().send(0, List.of(frame(-1, 2, 60)));
                    a.ethernetSockets().send(0, many);
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    test.assertTrue(a.ethernetSockets().bytesSent(0) == 60 + full && c.ethernetSockets().bytesReceived(0) == 120 + full, "all of it: " + c.ethernetSockets().bytesReceived(0));
                    // Both send to c in the same tick: more than fits its cable, so the switch keeps the rest
                    b.ethernetSockets().send(0, many);
                    a.ethernetSockets().send(0, many);
                })
                .thenIdle(1)
                .thenExecute(() -> test.assertTrue(c.ethernetSockets().bytesReceived(0) < 120 + 3 * full, "too fast"))
                .thenIdle(5)
                .thenExecute(() -> {
                    test.assertTrue(c.ethernetSockets().bytesReceived(0) == 120 + 3 * full, "nothing lost: " + c.ethernetSockets().bytesReceived(0) + " of " + b.ethernetSockets().bytesSent(0) + " and " + a.ethernetSockets().bytesSent(0));
                    // Without the cable in use the other one takes over
                    hold(player, Registry.SCREWDRIVER);
                    NetworkTests.socket(player, first, pairs.forwards(spare[0][0]) ? 1 : 2);
                    c.frames.clear();
                    a.ethernetSockets().send(0, List.of(frame(-1, 1, 60)));
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    test.assertTrue(c.frames.size() == 1, "the spare cable: " + c.frames.size());
                    CompoundTag saved = pairs.save(new CompoundTag(), level.registryAccess());
                    test.assertTrue(saved.getLongArray("switches").length >= 2, "saved");
                    level.setBlockAndUpdate(first, Blocks.AIR.defaultBlockState());
                    test.assertTrue(a.ethernetSockets().link(0) == Link.NO_CABLE && c.ethernetSockets().link(0) == Link.GOOD, "one switch is gone");
                    level.setBlockAndUpdate(second, Blocks.AIR.defaultBlockState());
                    for (int i = 0; i < 3; i++) {
                        level.setBlockAndUpdate(at.above(i), Blocks.AIR.defaultBlockState());
                    }
                    leave(test, player);
                })
                .thenSucceed();
    }

    /** Computers tell when they run and who sits at them. */
    @GameTest(template = "empty", timeoutTicks = 2000)
    public static void computersReportWhatHappens(GameTestHelper test) {
        PcCaseBlockEntity pc = ComputerTests.build(test);
        ServerPlayer player = enter(test);
        List<Event> events = events(pc.computerId());
        ComputerTests.switchOn(test, pc)
                .thenWaitUntil(() -> test.assertTrue(pc.running() != null, "not running"))
                .thenExecute(() -> {
                    test.assertTrue(events.size() == 1 && events.getFirst() instanceof ComputerEvent.Started started && !started.isAwakened(), "events: " + events);
                    pc.sleep();
                    test.assertTrue(events.size() == 2 && events.getLast() instanceof ComputerEvent.Stopped stopped && stopped.isAsleep(), "events: " + events);
                })
                .thenWaitUntil(() -> test.assertTrue(pc.running() != null, "should wake"))
                .thenExecute(() -> {
                    test.assertTrue(events.size() == 3 && events.getLast() instanceof ComputerEvent.Started started && started.isAwakened(), "events: " + events);
                    Seats.sit(player, pc);
                    Seats.sit(player, pc);
                    test.assertTrue(events.size() == 4 && events.getLast() instanceof ComputerEvent.Seated seated && seated.player() == player, "events: " + events);
                    player.moveTo(player.position().add(0, 30, 0));
                })
                .thenWaitUntil(() -> test.assertTrue(events.size() == 5 && events.getLast() instanceof ComputerEvent.Left, "events: " + events))
                .thenExecute(() -> {
                    pc.togglePower(player);
                    test.assertTrue(events.size() == 6 && events.getLast() instanceof ComputerEvent.Stopped stopped && !stopped.isAsleep(), "events: " + events);
                    leave(test, player);
                })
                .thenSucceed();
    }
}
