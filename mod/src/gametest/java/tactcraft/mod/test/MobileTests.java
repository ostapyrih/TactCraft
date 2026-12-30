package tactcraft.mod.test;

import static tactcraft.mod.test.ComputerTests.click;
import static tactcraft.mod.test.ComputerTests.enter;
import static tactcraft.mod.test.ComputerTests.leave;
import static tactcraft.mod.test.ComputerTests.see;
import static tactcraft.mod.test.ComputerTests.type;
import static tactcraft.mod.test.PhoneTests.emptyHand;
import static tactcraft.mod.test.PhoneTests.hold;

import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.DeferredBlock;
import tactcraft.api.CallEvent;
import tactcraft.api.SmsEvent;
import tactcraft.api.TactCraftApi;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.computer.CaseInventory;
import tactcraft.mod.mobile.Dishes;
import tactcraft.mod.mobile.MobileItem;
import tactcraft.mod.mobile.Mobiles;
import tactcraft.mod.mobile.RegisterBlockEntity;
import tactcraft.mod.mobile.SwitchBlockEntity;
import tactcraft.mod.mobile.TowerBlockEntity;
import tactcraft.mod.network.MobileActionPayload;
import tactcraft.mod.network.MobileActionPayload.Action;
import tactcraft.mod.network.MobilePayload.Phase;
import tactcraft.mod.radio.AnalyzerBlockEntity;
import tactcraft.mod.walkie.Walkies;
import tactcraft.mod.telephone.Conversations;
import tactcraft.mod.walkie.ChargerBlockEntity;
import tactcraft.mod.telephone.ExchangeBlockEntity;
import tactcraft.mod.telephone.PhoneBlockEntity;
import tactcraft.telephone.MobileSwitch;

@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class MobileTests {
    private MobileTests() { }

    @SuppressWarnings("unchecked")
    static <T> T place(ServerLevel level, BlockPos pos, DeferredBlock<?> block, Direction facing) {
        level.setBlockAndUpdate(pos, block.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing));
        return (T) level.getBlockEntity(pos);
    }

    static void trunk(ServerPlayer player, BlockPos from, BlockPos to) {
        hold(player, Registry.TRUNK_CABLE);
        click(player, from, Direction.UP, 0.5);
        click(player, to, Direction.UP, 0.5);
        if (!player.getMainHandItem().isEmpty() && !player.isCreative()) {
            throw new IllegalStateException("the trunk cable does not fit");
        }
    }

    static void act(ServerPlayer player, Action action, String number, String text) {
        Mobiles.act(player, new MobileActionPayload(false, action, number, text));
    }

    private static Phase phase(ServerPlayer player) { return Mobiles.state(player.getMainHandItem()).phase(); }

    private static void expect(GameTestHelper test, ServerPlayer player, Phase phase) {
        test.assertTrue(phase(player) == phase, player.getMainHandItem() + " should be " + phase + ", but is " + phase(player));
    }

    /**
     * Whether the call has come to the exchange. The ticks of a test do not wait for the thread that works out the air, so the
     * telephone may lose the tower on the way. Then the player dials again.
     */
    private static void dialled(GameTestHelper test, ServerPlayer player, MobileSwitch centre, String number) {
        if (centre.calls() == 0 && phase(player) == Phase.READY) {
            act(player, Action.DIAL, number, "");
        }
        test.assertTrue(centre.calls() == 1, "no call, the telephone is " + phase(player));
    }

    /** Has a card made at the register and puts it into the telephone. */
    static void subscribe(ServerPlayer player, BlockPos register, ItemStack phone) {
        hold(player, Registry.SIM_CARD);
        click(player, register, Direction.NORTH, 0.5);
        player.setItemInHand(InteractionHand.OFF_HAND, player.getMainHandItem());
        player.setItemInHand(InteractionHand.MAIN_HAND, phone);
        player.setShiftKeyDown(true);
        player.gameMode.useItem(player, player.level(), phone, InteractionHand.MAIN_HAND);
        player.setShiftKeyDown(false);
        if (!player.getOffhandItem().isEmpty() || phone.get(Registry.SUBSCRIPTION.get()) == null) {
            throw new IllegalStateException("the card is not in the telephone");
        }
        act(player, Action.POWER, "", "");
    }

    /** A whole network: MSC runs on the computer, two telephones register over the air, talk and send a message. */
    @GameTest(template = "empty", timeoutTicks = 12_000, batch = "mobileTelephones")
    public static void mobileTelephonesWork(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = test.absolutePos(ComputerTests.POS);
        ServerPlayer anna = enter(test), bohdan = enter(test);
        PcCaseBlockEntity pc = ComputerTests.build(test);
        TestComputer.put(pc, 10, Registry.CARD_SERIAL);
        pc.parts().setStackInSlot(9, ItemStack.EMPTY);
        pc.parts().setStackInSlot(14, ItemStack.EMPTY);
        TestComputer.put(pc, CaseInventory.FIRST_DRIVE + 1, Registry.FLOPPY_DRIVE_360K);
        pc.insertFloppy(anna, Registry.FLOPPY_FREEDOS.toStack(), 0);
        pc.insertFloppy(anna, Registry.FLOPPY_OPERATOR.toStack(), 1);

        SwitchBlockEntity centre = place(level, at.west(), Registry.MSC_RACK, Direction.NORTH);
        RegisterBlockEntity register = place(level, at.west().south(2), Registry.HLR_RACK, Direction.NORTH);
        TowerBlockEntity tower = place(level, at.west(2), Registry.BTS_CABINET, Direction.NORTH);
        BlockPos antenna = at.west(2).above(3);
        level.setBlockAndUpdate(antenna, Registry.CELL_ANTENNA_OMNI.get().defaultBlockState());
        tower.connectAntenna(0, antenna);
        TestPower.connectTower(level, at.west(2).south(), tower.getBlockPos(), centre.getBlockPos(), register.getBlockPos());
        trunk(anna, centre.getBlockPos(), register.getBlockPos());
        trunk(anna, centre.getBlockPos(), tower.getBlockPos());
        test.assertTrue(centre.isPeer(tower.getBlockPos()) && centre.isPeer(register.getBlockPos()), "trunks");
        hold(anna, Registry.BTS_CARRIER_MODULE);
        click(anna, tower.getBlockPos(), Direction.NORTH, 0.5);
        test.assertTrue(anna.getMainHandItem().isEmpty(), "no module");
        hold(anna, Registry.SERIAL_CABLE);
        click(anna, centre.getBlockPos(), Direction.SOUTH, 0.2);
        click(anna, at, Direction.SOUTH, 0.2);
        test.assertTrue(centre.cable(0) != null, "no serial cable");
        ItemStack a = Registry.PHONE_GSM_CANDYBAR.toStack(), b = Registry.PHONE_GSM_BRICK.toStack();

        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(pc.mains().isPresent() && centre.isOn() && register.isOn() && tower.tower().isWorking(),
                        "no power: " + pc.mains().isPresent() + centre.isOn() + register.isOn() + tower.tower().isWorking()))
                .thenExecute(() -> {
                    pc.togglePower(anna);
                    subscribe(anna, register.getBlockPos(), a);
                    subscribe(bohdan, register.getBlockPos(), b);
                })
                .thenWaitUntil(() -> see(test, pc, "Press any key"))
                .thenExecute(() -> type(pc, 0x01, 0x81))
                .thenWaitUntil(() -> see(test, pc, "A:\\>"))
                .thenExecute(() -> {
                    type(pc, "b");
                    type(pc, 0x2A, 0x27, 0xA7, 0xAA);  // a colon
                    type(pc, "msc\r");
                })
                .thenWaitUntil(() -> see(test, pc, "The switching centre is ready"))
                .thenWaitUntil(() -> {
                    expect(test, anna, Phase.READY);
                    expect(test, bohdan, Phase.READY);
                })
                .thenExecute(() -> {
                    test.assertTrue(Mobiles.state(a).bars() > 0 && Mobiles.state(a).network().equals("SOTA"), "display: " + Mobiles.state(a));
                    act(anna, Action.DIAL, "5002", "");
                })
                .thenWaitUntil(() -> {
                    expect(test, bohdan, Phase.INCOMING);
                    expect(test, anna, Phase.RINGING);
                })
                .thenExecute(() -> {
                    test.assertTrue(Mobiles.state(b).party().equals("5001"), "caller: " + Mobiles.state(b));
                    act(bohdan, Action.ANSWER, "", "");
                })
                .thenWaitUntil(() -> test.assertTrue(bohdan.getUUID().equals(Conversations.listener(anna.getUUID())), "they do not hear each other"))
                .thenIdle(130)
                .thenExecute(() -> {
                    expect(test, anna, Phase.TALKING);
                    see(test, pc, "5002 answers");
                    act(anna, Action.HANG_UP, "", "");
                })
                .thenWaitUntil(() -> expect(test, bohdan, Phase.READY))
                .thenExecute(() -> {
                    test.assertTrue(Conversations.listener(anna.getUUID()) == null, "they still hear each other");
                    ApiTests.sawOneCall(test, TactCraftApi.subscriber(a), CallEvent.Kind.MOBILE, anna);
                    test.assertTrue(ApiTests.events(TactCraftApi.subscriber(b)).isEmpty(), "who is called has no events");
                    ApiTests.REFUSED.add(TactCraftApi.subscriber(b));
                    act(bohdan, Action.SEND, "5001", "Hello");
                })
                .thenWaitUntil(() -> test.assertTrue(MobileItem.memory(a).texts().equals(List.of(
                        new tactcraft.mod.mobile.Memory.Text("5002", "Hello", false))), "no message: " + MobileItem.memory(a)))
                .thenExecute(() -> {
                    var events = ApiTests.events(TactCraftApi.subscriber(b));
                    test.assertTrue(events.size() == 2 && events.getLast() instanceof SmsEvent last && ApiTests.events(last.message()).size() == 2
                            && last.receiver().equals(TactCraftApi.subscriber(a)), "it should come twice: " + events);
                })
                .thenExecute(() -> {
                    act(bohdan, Action.POWER, "", "");
                    act(anna, Action.DIAL, "5002", "");
                })
                .thenWaitUntil(() -> expect(test, anna, Phase.ABSENT))
                .thenExecute(() -> {  // a register keeps its subscribers when it is moved
                    ItemStack item = net.minecraft.world.level.block.Block.getDrops(register.getBlockState(), level, register.getBlockPos(), register).getFirst();
                    level.setBlockAndUpdate(register.getBlockPos(), Registry.HLR_RACK.get().defaultBlockState());
                    RegisterBlockEntity moved = (RegisterBlockEntity) level.getBlockEntity(register.getBlockPos());
                    moved.applyComponentsFromItemStack(item);
                    test.assertTrue(moved.home().all().size() == 2, "subscribers: " + moved.home().all().size());
                })
                .thenExecute(() -> {
                    emptyHand(anna);
                    emptyHand(bohdan);
                    leave(test, anna);
                    leave(test, bohdan);
                })
                .thenSucceed();
    }

    private static void tell(MobileSwitch centre, String line) { centre.receive((line + "\r").getBytes(StandardCharsets.US_ASCII)); }

    /** The first generation, a pager, and calls to and from a telephone on a cable. The test does what MSC and PBX would. */
    @GameTest(template = "empty", timeoutTicks = 2000, batch = "firstGeneration")
    public static void firstGenerationCallsLandlines(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = test.absolutePos(ComputerTests.POS);
        ServerPlayer anna = enter(test), bohdan = enter(test);
        SwitchBlockEntity centre = place(level, at.west(), Registry.MSC_RACK, Direction.NORTH);
        RegisterBlockEntity register = place(level, at.west().south(2), Registry.HLR_RACK, Direction.NORTH);
        TowerBlockEntity tower = place(level, at.west(2), Registry.BTS_CABINET, Direction.NORTH);
        BlockPos antenna = at.west(2).above(3);
        level.setBlockAndUpdate(antenna, Registry.CELL_ANTENNA_SECTOR.get().defaultBlockState());
        tower.connectAntenna(1, antenna);
        TestPower.connectTower(level, at.west(2).south(), tower.getBlockPos(), centre.getBlockPos(), register.getBlockPos());
        TowerBlockEntity second = place(level, at.west(3), Registry.BTS_CABINET, Direction.NORTH);
        level.setBlockAndUpdate(at.west(3).above(3), Registry.CELL_ANTENNA_OMNI.get().defaultBlockState());
        second.connectAntenna(0, at.west(3).above(3));
        TestPower.connectTower(level, at.west(3).south(), second.getBlockPos());
        trunk(anna, centre.getBlockPos(), second.getBlockPos());
        ExchangeBlockEntity exchange = PhoneTests.exchange(anna, at);
        TestPower.connect(level, at, Direction.NORTH, exchange.getBlockPos());
        PhoneBlockEntity desk = PhoneTests.phone(bohdan, at.above(2), false, Direction.SOUTH);
        PhoneTests.wire(bohdan, desk, exchange, 0);
        emptyHand(bohdan);
        trunk(anna, centre.getBlockPos(), register.getBlockPos());
        trunk(anna, centre.getBlockPos(), tower.getBlockPos());
        trunk(anna, exchange.getBlockPos(), centre.getBlockPos());
        hold(anna, Registry.BTS_CARRIER_MODULE);
        click(anna, tower.getBlockPos(), Direction.NORTH, 0.5);
        hold(anna, Registry.BTS_CARRIER_MODULE);
        click(anna, second.getBlockPos(), Direction.NORTH, 0.5);
        ItemStack brick = Registry.PHONE_BRICK.toStack(), pager = Registry.PAGER.toStack();

        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(exchange.isOn() && centre.isOn() && register.isOn() && tower.tower().isWorking(), "no power"))
                .thenExecute(() -> {
                    for (TowerBlockEntity each : List.of(tower, second)) {
                        RadioStationTests.type(each, "mode 1g");
                    }
                    RadioStationTests.type(tower, "power 1");
                    RadioStationTests.type(second, "off");
                    RadioStationTests.type(second, "chan 20");
                    for (ItemStack phone : List.of(brick, pager)) {
                        anna.setItemInHand(InteractionHand.MAIN_HAND, phone);
                        click(anna, register.getBlockPos(), Direction.NORTH, 0.5);
                        act(anna, Action.POWER, "", "");
                    }
                    anna.setItemInHand(InteractionHand.MAIN_HAND, brick);
                    anna.setItemInHand(InteractionHand.OFF_HAND, pager);
                })
                .thenWaitUntil(() -> {
                    expect(test, anna, Phase.READY);
                    test.assertTrue(Mobiles.state(pager).phase() == Phase.READY, "pager: " + Mobiles.state(pager));
                })
                .thenExecute(() -> {
                    test.assertFalse(tower.tower().settings().gsm(), "still GSM");
                    centre.hardware().start();  // calls count from here
                    act(anna, Action.DIAL, "101", "");
                })
                .thenWaitUntil(() -> dialled(test, anna, centre.hardware(), "101"))
                .thenExecute(() -> tell(centre.hardware(), "OUT 1 101"))
                .thenWaitUntil(() -> expect(test, anna, Phase.RINGING))
                .thenExecute(() -> {
                    exchange.hardware().receive("RING 1\r".getBytes(StandardCharsets.US_ASCII));
                    click(bohdan, desk.getBlockPos(), Direction.UP, 0.4);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    exchange.hardware().receive("CONNECT 1 T1\r".getBytes(StandardCharsets.US_ASCII));
                })
                .thenWaitUntil(() -> {
                    expect(test, anna, Phase.TALKING);
                    test.assertTrue(bohdan.getUUID().equals(Conversations.listener(anna.getUUID())), "Bohdan hears nothing");
                    test.assertTrue(anna.getUUID().equals(Conversations.listener(bohdan.getUUID())), "Anna hears nothing");
                })
                .thenExecute(() -> RadioStationTests.type(second, "on"))  // a much stronger tower takes the call over
                .thenWaitUntil(() -> test.assertTrue(second.tower().busySlots() == 1, "no handover"))
                .thenExecute(() -> {
                    expect(test, anna, Phase.TALKING);
                    test.assertTrue(tower.tower().busySlots() == 0, "the old channel is still taken");
                })
                .thenExecute(() -> act(anna, Action.HANG_UP, "", ""))
                .thenIdle(5)
                .thenExecute(() -> {
                    test.assertTrue(Conversations.listener(bohdan.getUUID()) == null, "the call is over");
                    exchange.hardware().receive("DIAL 1 5002 101\r".getBytes(StandardCharsets.US_ASCII));
                    test.assertTrue(centre.hardware().calls() == 1, "no call from the exchange");
                    tell(centre.hardware(), "RING 2 5002");
                    tell(centre.hardware(), "TONE 2 PAGED");
                })
                .thenWaitUntil(() -> test.assertTrue(MobileItem.memory(pager).unread() == 1, "the pager shows nothing"))
                .thenExecute(() -> {
                    test.assertTrue(MobileItem.memory(pager).texts().getFirst().from().equals("101"), "number: " + MobileItem.memory(pager));
                    anna.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                    emptyHand(anna);
                    leave(test, anna);
                    leave(test, bohdan);
                })
                .thenSucceed();
    }

    /** A guest in another network is called from there, goes home when it sees its own tower, and an analyser hears the talk. */
    @GameTest(template = "empty", timeoutTicks = 3000, batch = "roaming")
    public static void guestsRoamAndGoHome(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = test.absolutePos(ComputerTests.POS);
        ServerPlayer anna = enter(test), bohdan = enter(test);
        List<SwitchBlockEntity> centres = new java.util.ArrayList<>();
        List<RegisterBlockEntity> registers = new java.util.ArrayList<>();
        List<TowerBlockEntity> towers = new java.util.ArrayList<>();
        for (BlockPos base : List.of(at.west(2), at.east())) {
            SwitchBlockEntity centre = place(level, base.east(), Registry.MSC_RACK, Direction.NORTH);
            RegisterBlockEntity register = place(level, base.east().south(2), Registry.HLR_RACK, Direction.NORTH);
            TowerBlockEntity tower = place(level, base, Registry.BTS_CABINET, Direction.NORTH);
            level.setBlockAndUpdate(base.above(3), Registry.CELL_ANTENNA_OMNI.get().defaultBlockState());
            tower.connectAntenna(0, base.above(3));
            TestPower.connectTower(level, base.south(), tower.getBlockPos(), centre.getBlockPos(), register.getBlockPos());
            trunk(anna, centre.getBlockPos(), register.getBlockPos());
            trunk(anna, centre.getBlockPos(), tower.getBlockPos());
            hold(anna, Registry.BTS_CARRIER_MODULE);
            click(anna, tower.getBlockPos(), Direction.NORTH, 0.5);
            centres.add(centre);
            registers.add(register);
            towers.add(tower);
        }
        trunk(anna, centres.get(0).getBlockPos(), centres.get(1).getBlockPos());
        registers.get(1).home().command(new String[] {"NAME", "NORD"});
        registers.get(1).home().command(new String[] {"FIRST", "6001"});
        BlockPos ear = at.north();
        level.setBlockAndUpdate(ear, Registry.ANALYZER.get().defaultBlockState());
        AnalyzerBlockEntity analyzer = (AnalyzerBlockEntity) level.getBlockEntity(ear);
        TestPower.connect(level, ear, Direction.SOUTH, ear);
        ItemStack home = Registry.PHONE_BRICK.toStack(), guest = Registry.PHONE_BRICK.toStack();
        MobileSwitch centre = centres.getFirst().hardware();

        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(centres.stream().allMatch(SwitchBlockEntity::isOn) && registers.stream().allMatch(RegisterBlockEntity::isOn)
                        && towers.stream().allMatch(t -> t.tower().isWorking()), "no power"))
                .thenExecute(() -> {
                    towers.forEach(tower -> RadioStationTests.type(tower, "mode 1g"));
                    RadioStationTests.type(towers.get(0), "chan 10");
                    RadioStationTests.type(towers.get(1), "chan 60");
                    RadioStationTests.type(towers.get(1), "off");
                    anna.setItemInHand(InteractionHand.MAIN_HAND, home);
                    click(anna, registers.get(0).getBlockPos(), Direction.NORTH, 0.5);
                    act(anna, Action.POWER, "", "");
                    bohdan.setItemInHand(InteractionHand.MAIN_HAND, guest);
                    click(bohdan, registers.get(1).getBlockPos(), Direction.NORTH, 0.5);
                    act(bohdan, Action.POWER, "", "");
                })
                .thenWaitUntil(() -> {
                    expect(test, anna, Phase.READY);
                    expect(test, bohdan, Phase.NOT_ALLOWED);
                })
                .thenExecute(() -> {
                    test.assertTrue(centres.getFirst().status().stream().anyMatch(line -> line.endsWith("MSC ON")), "links: " + centres.getFirst().status());
                    registers.get(0).home().command(new String[] {"ROAM", "NORD", "ON"});
                    act(bohdan, Action.POWER, "", "");
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    test.assertTrue("NONE".equals(centres.getFirst().find("6001")), "one side is not enough: " + centres.getFirst().find("6001"));
                    registers.get(1).home().command(new String[] {"ROAM", "SOTA", "ON"});
                    act(bohdan, Action.POWER, "", "");
                })
                .thenWaitUntil(() -> expect(test, bohdan, Phase.READY))
                .thenExecute(() -> {
                    test.assertTrue(Mobiles.state(guest).network().equals("SOTA R"), "network: " + Mobiles.state(guest));
                    centre.start();
                    act(anna, Action.DIAL, "6001", "");
                })
                .thenWaitUntil(() -> dialled(test, anna, centre, "6001"))
                .thenExecute(() -> tell(centre, "RING 1 6001"))
                .thenWaitUntil(() -> expect(test, bohdan, Phase.INCOMING))
                .thenExecute(() -> act(bohdan, Action.ANSWER, "", ""))
                .thenWaitUntil(() -> test.assertTrue(bohdan.getUUID().equals(Conversations.listener(anna.getUUID())), "they do not hear each other"))
                // Anna was the first to take a channel: slot 1 of carrier 10. The tower sends 45 MHz higher what Bohdan says.
                .thenExecute(() -> RadioStationTests.type(analyzer, "listen 936.9375"))
                .thenWaitUntil(() -> test.assertTrue(hearsAt(ear, anna, bohdan), "Anna does not hear Bohdan from the analyser: " + analyzer.sound()))
                .thenExecute(() -> RadioStationTests.type(analyzer, "listen 891.9375"))
                .thenWaitUntil(() -> test.assertTrue(hearsAt(ear, bohdan, anna), "Bohdan does not hear Anna from the analyser: " + analyzer.sound()))
                .thenExecute(() -> {
                    RadioStationTests.type(analyzer, "listen off");
                    act(bohdan, Action.HANG_UP, "", "");
                })
                .thenWaitUntil(() -> expect(test, anna, Phase.READY))
                .thenExecute(() -> {
                    test.assertFalse(analyzer.sound().on(), "the analyser still plays");
                    RadioStationTests.type(towers.get(1), "on");
                })
                .thenWaitUntil(() -> test.assertTrue(phase(bohdan) == Phase.READY && Mobiles.state(guest).network().equals("NORD"), "not home: " + Mobiles.state(guest)))
                .thenExecute(() -> act(anna, Action.DIAL, "6001", ""))
                .thenWaitUntil(() -> dialled(test, anna, centre, "6001"))
                .thenExecute(() -> tell(centre, "RING 2 6001"))
                .thenWaitUntil(() -> expect(test, bohdan, Phase.INCOMING))
                .thenExecute(() -> act(bohdan, Action.ANSWER, "", ""))
                .thenWaitUntil(() -> {
                    expect(test, anna, Phase.TALKING);
                    test.assertTrue(anna.getUUID().equals(Conversations.listener(bohdan.getUUID())), "no talk between networks");
                    test.assertTrue(towers.get(1).tower().busySlots() == 1, "Bohdan is not at the own tower");
                })
                .thenExecute(() -> act(anna, Action.HANG_UP, "", ""))
                .thenWaitUntil(() -> expect(test, bohdan, Phase.READY))
                .thenExecute(() -> {
                    emptyHand(anna);
                    emptyHand(bohdan);
                    leave(test, anna);
                    leave(test, bohdan);
                })
                .thenSucceed();
    }

    private static boolean hearsAt(BlockPos analyzer, ServerPlayer listener, ServerPlayer speaker) {
        return Walkies.listeners(speaker.getUUID()).stream().anyMatch(l -> l.player().equals(listener.getUUID()) && analyzer.equals(l.station()));
    }

    /** TERM talks to a telephone in a cradle: it asks for the number, calls another cradle, and sends a message. */
    @GameTest(template = "empty", timeoutTicks = 6000, batch = "dataCalls")
    public static void telephonesInCradlesAreModems(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = test.absolutePos(ComputerTests.POS);
        ServerPlayer anna = enter(test);
        PcCaseBlockEntity pc = ComputerTests.build(test);
        TestComputer.put(pc, 10, Registry.CARD_SERIAL);
        pc.parts().setStackInSlot(9, ItemStack.EMPTY);
        pc.parts().setStackInSlot(14, ItemStack.EMPTY);
        pc.insertFloppy(anna, Registry.FLOPPY_FREEDOS.toStack(), 0);
        SwitchBlockEntity centre = place(level, at.west(), Registry.MSC_RACK, Direction.NORTH);
        RegisterBlockEntity register = place(level, at.west().south(2), Registry.HLR_RACK, Direction.NORTH);
        TowerBlockEntity tower = place(level, at.west(2), Registry.BTS_CABINET, Direction.NORTH);
        level.setBlockAndUpdate(at.west(2).above(3), Registry.CELL_ANTENNA_OMNI.get().defaultBlockState());
        tower.connectAntenna(0, at.west(2).above(3));
        TestPower.connectTower(level, at.west(2).south(), tower.getBlockPos(), centre.getBlockPos(), register.getBlockPos());
        trunk(anna, centre.getBlockPos(), register.getBlockPos());
        trunk(anna, centre.getBlockPos(), tower.getBlockPos());
        hold(anna, Registry.BTS_CARRIER_MODULE);
        click(anna, tower.getBlockPos(), Direction.NORTH, 0.5);
        List<ChargerBlockEntity> cradles = new java.util.ArrayList<>();
        for (BlockPos pos : List.of(at.west().above(3), at.west().above(3).north())) {
            cradles.add(place(level, pos, Registry.CHARGER, Direction.NORTH));
        }
        hold(anna, Registry.SERIAL_CABLE);
        click(anna, cradles.getFirst().getBlockPos(), Direction.UP, 0.2);
        test.assertTrue(Cables.held(anna) == null, "the wrong cable fits the cradle");
        hold(anna, Registry.PHONE_DATA_CABLE);
        click(anna, cradles.getFirst().getBlockPos(), Direction.UP, 0.2);
        click(anna, at, Direction.SOUTH, 0.2);
        test.assertTrue(cradles.getFirst().cable(0) != null && anna.getMainHandItem().isEmpty(), "no data cable");
        MobileSwitch hardware = centre.hardware();

        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(pc.mains().isPresent() && centre.isOn() && register.isOn() && tower.tower().isWorking(), "no power"))
                .thenExecute(() -> {
                    pc.togglePower(anna);
                    for (ChargerBlockEntity cradle : cradles) {
                        subscribe(anna, register.getBlockPos(), Registry.PHONE_GSM_CANDYBAR.toStack());
                        click(anna, cradle.getBlockPos(), Direction.UP, 0.2);
                        test.assertTrue(anna.getMainHandItem().isEmpty(), "not in the cradle");
                    }
                })
                .thenWaitUntil(() -> see(test, pc, "Press any key"))
                .thenExecute(() -> type(pc, 0x01, 0x81))
                .thenWaitUntil(() -> see(test, pc, "A:\\>"))
                .thenExecute(() -> type(pc, "term\r"))
                .thenWaitUntil(() -> see(test, pc, "Esc"))
                .thenWaitUntil(() -> test.assertTrue(cradles.stream().allMatch(c -> Mobiles.state(c.content()).phase() == Phase.READY), "not registered"))
                .thenExecute(() -> {
                    type(pc, "at");
                    type(pc, 0x2A, 0x0D, 0x8D, 0xAA);  // a plus
                    type(pc, "cbc\r");
                })
                .thenWaitUntil(() -> see(test, pc, "+CBC: 1,"))
                .thenExecute(() -> {
                    cradles.get(1).dataPort().modem().receive("ATS0=1\r".getBytes(StandardCharsets.US_ASCII));
                    hardware.start();
                    type(pc, "atdt5002\r");
                })
                .thenWaitUntil(() -> test.assertTrue(hardware.calls() == 1, "no call"))
                .thenExecute(() -> tell(hardware, "RING 1 5002"))
                .thenWaitUntil(() -> see(test, pc, "CONNECT 9600"))
                .thenWaitUntil(() -> test.assertTrue(cradles.get(1).dataPort().modem().hasCarrier(), "the other end is not ready"))
                .thenExecute(() -> {
                    cradles.get(1).dataPort().modem().takeOutput();
                    cradles.get(1).dataPort().modem().receive("Hello from afar".getBytes(StandardCharsets.US_ASCII));
                })
                .thenWaitUntil(() -> see(test, pc, "Hello from afar"))
                .thenExecute(() -> cradles.get(1).swap(ItemStack.EMPTY))
                .thenWaitUntil(() -> see(test, pc, "NO CARRIER"))
                .thenWaitUntil(() -> test.assertTrue(hardware.calls() == 0 && Mobiles.state(cradles.getFirst().content()).phase() == Phase.READY, "the call is not over"))
                .thenExecute(() -> cradles.getFirst().dataPort().modem().receive("AT+CMGS=\"5001\"\rTo myself\u001A".getBytes(StandardCharsets.US_ASCII)))
                .thenWaitUntil(() -> see(test, pc, "+CMGS: 1"))
                .thenExecute(() -> tell(hardware, "SEND 2"))
                .thenWaitUntil(() -> see(test, pc, "+CMTI"))
                .thenExecute(() -> {
                    test.assertTrue(MobileItem.memory(cradles.getFirst().content()).texts().getFirst().text().equals("To myself"), "text");
                    leave(test, anna);
                })
                .thenSucceed();
    }

    /** A trunk that goes through the air. */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "dishes")
    public static void dishesCarryATrunk(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        ServerPlayer player = enter(test);
        BlockPos one = test.absolutePos(new BlockPos(2, 1, 0)), two = test.absolutePos(new BlockPos(2, 1, 4));
        place(level, one, Registry.MICROWAVE_DISH, Direction.SOUTH);
        place(level, two, Registry.MICROWAVE_DISH, Direction.NORTH);
        SwitchBlockEntity centre = place(level, one.above(2), Registry.MSC_RACK, Direction.NORTH);
        RegisterBlockEntity register = place(level, two.above(2), Registry.HLR_RACK, Direction.NORTH);
        trunk(player, centre.getBlockPos(), one);
        hold(player, Registry.SCREWDRIVER);
        click(player, one, Direction.UP, 0.5);
        click(player, two, Direction.UP, 0.5);
        trunk(player, two, register.getBlockPos());
        test.assertTrue(centre.isPeer(register.getBlockPos()), "the trunk does not go through");
        TestPower.connect(level, test.absolutePos(new BlockPos(2, 1, 1)), Direction.NORTH, one);
        if (TestPower.exists()) {
            TestPower.plugIn(level, test.absolutePos(new BlockPos(2, 1, 1)), Direction.NORTH, 1, two);
        }
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(Dishes.areUp(level, List.of(one, two)), "no link"))
                .thenExecute(() -> {
                    level.removeBlock(two, false);
                    test.assertFalse(centre.isPeer(register.getBlockPos()), "a dish is gone, but not the trunk");
                    leave(test, player);
                })
                .thenSucceed();
    }
}
