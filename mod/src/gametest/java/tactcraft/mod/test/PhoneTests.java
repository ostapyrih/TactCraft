package tactcraft.mod.test;

import static tactcraft.mod.test.ComputerTests.click;
import static tactcraft.mod.test.ComputerTests.enter;
import static tactcraft.mod.test.ComputerTests.leave;
import static tactcraft.mod.test.ComputerTests.see;
import static tactcraft.mod.test.ComputerTests.type;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import tactcraft.emulator.SerialEvent;
import tactcraft.api.CallEvent;
import tactcraft.api.TactCraftApi;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.computer.CaseInventory;
import tactcraft.mod.computer.FloppyItem;
import tactcraft.mod.telephone.Conversations;
import tactcraft.mod.power.BatteryCabinetBlockEntity;
import tactcraft.mod.telephone.ExchangeBlockEntity;
import tactcraft.mod.telephone.ExchangeSockets;
import tactcraft.mod.telephone.PhoneBlock;
import tactcraft.mod.telephone.PhoneBlockEntity;
import tactcraft.mod.telephone.PhoneKeys;
import tactcraft.mod.telephone.PhoneModemBlockEntity;
import tactcraft.telephone.Tone;

@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class PhoneTests {
    static void hold(ServerPlayer player, DeferredItem<? extends Item> item) {
        player.setItemInHand(InteractionHand.MAIN_HAND, item.toStack());
    }

    static void emptyHand(ServerPlayer player) { player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY); }

    static void clickAt(ServerPlayer player, BlockPos pos, Direction side, Vec3 at) {
        player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atLowerCornerOf(pos).add(at), side, pos, false));
    }

    static PhoneBlockEntity phone(ServerPlayer player, BlockPos pos, boolean rotary, Direction facing) {
        player.level().setBlockAndUpdate(pos, (rotary ? Registry.PHONE_ROTARY : Registry.PHONE_DESK).get().defaultBlockState()
                .setValue(PhoneBlock.FACING, facing));
        return (PhoneBlockEntity) player.level().getBlockEntity(pos);
    }

    static void dial(ServerPlayer player, PhoneBlockEntity phone, String number) {
        PhoneBlock block = (PhoneBlock) phone.getBlockState().getBlock();
        for (char key : number.toCharArray()) {
            clickAt(player, phone.getBlockPos(), Direction.UP,
                    PhoneKeys.middle(block.kind(), phone.getBlockState().getValue(PhoneBlock.FACING), key));
        }
    }

    static ExchangeBlockEntity exchange(ServerPlayer player, BlockPos pos) {
        player.level().setBlockAndUpdate(pos, Registry.PHONE_EXCHANGE.get().defaultBlockState());
        return (ExchangeBlockEntity) player.level().getBlockEntity(pos);
    }

    static void wire(ServerPlayer player, PhoneBlockEntity phone, ExchangeBlockEntity exchange, int line) {
        hold(player, Registry.PHONE_CABLE);
        click(player, phone.getBlockPos(), Direction.NORTH, 0.1);
        clickAt(player, exchange.getBlockPos(), Direction.NORTH, ExchangeSockets.socket(Direction.NORTH, line));
        if (!player.getMainHandItem().isEmpty() || !phone.getBlockPos().equals(exchange.device(line)) || phone.line() != line) {
            throw new IllegalStateException("no line " + line);
        }
    }

    /** A real call: PBX runs on the computer, one player dials and the other one answers. */
    @GameTest(template = "empty", timeoutTicks = 12_000)
    public static void playersCallEachOther(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = test.absolutePos(ComputerTests.POS);
        ServerPlayer anna = enter(test), bohdan = enter(test);
        PcCaseBlockEntity pc = ComputerTests.build(test);
        TestComputer.put(pc, 10, Registry.CARD_SERIAL);
        pc.parts().setStackInSlot(9, ItemStack.EMPTY);
        pc.parts().setStackInSlot(14, ItemStack.EMPTY);
        TestComputer.put(pc, CaseInventory.FIRST_DRIVE + 1, Registry.FLOPPY_DRIVE_360K);
        pc.insertFloppy(anna, Registry.FLOPPY_FREEDOS.toStack(), 0);
        pc.insertFloppy(anna, Registry.FLOPPY_PBX.toStack(), 1);
        ExchangeBlockEntity exchange = exchange(anna, at.west());
        if (TestPower.exists()) {
            TestPower.unplug(level, at, Direction.NORTH, 1);
            TestPower.plugIn(level, at, Direction.NORTH, 1, exchange.getBlockPos());
        }
        hold(anna, Registry.SERIAL_CABLE);
        click(anna, exchange.getBlockPos(), Direction.SOUTH, 0.2);
        click(anna, at, Direction.SOUTH, 0.2);
        test.assertTrue(anna.getMainHandItem().isEmpty() && exchange.cable(0) != null, "no serial cable");
        PhoneBlockEntity rotary = phone(anna, at.west().above(2), true, Direction.EAST);
        PhoneBlockEntity desk = phone(anna, at.above(3), false, Direction.SOUTH);
        wire(anna, rotary, exchange, 0);
        wire(bohdan, desk, exchange, 23);

        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(pc.mains().isPresent() && exchange.isOn(), "no power"))
                .thenExecute(() -> pc.togglePower(anna))
                .thenWaitUntil(() -> see(test, pc, "Press any key"))
                .thenExecute(() -> type(pc, 0x01, 0x81))
                .thenWaitUntil(() -> see(test, pc, "A:\\>"))
                .thenExecute(() -> {
                    type(pc, "b");
                    type(pc, 0x2A, 0x27, 0xA7, 0xAA);  // a colon
                    type(pc, "pbx\r");
                })
                .thenWaitUntil(() -> see(test, pc, "The exchange is ready"))
                .thenExecute(() -> {
                    click(anna, rotary.getBlockPos(), Direction.UP, 0.4);
                    test.assertTrue(rotary.isHeldBy(anna), "should hold the handset");
                })
                .thenWaitUntil(() -> test.assertTrue(rotary.tone() == Tone.DIAL, "no dial tone"))
                .thenExecute(() -> dial(anna, rotary, "124"))
                .thenWaitUntil(() -> test.assertTrue(rotary.tone() == Tone.RINGING, "it should ring"))
                .thenExecute(() -> {
                    see(test, pc, "101 calls 124");
                    click(bohdan, desk.getBlockPos(), Direction.UP, 0.4);
                })
                .thenWaitUntil(() -> {
                    test.assertTrue(bohdan.getUUID().equals(Conversations.listener(anna.getUUID())), "Bohdan hears nothing");
                    test.assertTrue(anna.getUUID().equals(Conversations.listener(bohdan.getUUID())), "Anna hears nothing");
                    test.assertTrue(rotary.tone() == Tone.OFF, "a tone disturbs them");
                })
                .thenExecute(() -> click(anna, rotary.getBlockPos(), Direction.WEST, 0.1))
                .thenWaitUntil(() -> test.assertTrue(desk.tone() == Tone.BUSY, "Bohdan should notice"))
                .thenExecute(() -> {
                    test.assertTrue(Conversations.listener(bohdan.getUUID()) == null, "the call is over");
                    bohdan.moveTo(bohdan.position().add(0, 9, 0));  // the cord is not that long
                })
                .thenWaitUntil(() -> test.assertBlockProperty(ComputerTests.POS.above(3), PhoneBlock.OFF_HOOK, false))
                .thenExecute(() -> {
                    bohdan.moveTo(bohdan.position().add(0, -9, 0));
                    emptyHand(bohdan);
                    click(bohdan, desk.getBlockPos(), Direction.UP, 0.4);
                })
                .thenWaitUntil(() -> test.assertTrue(desk.tone() == Tone.DIAL, "no dial tone for Bohdan"))
                .thenExecute(() -> dial(bohdan, desk, "101"))
                .thenWaitUntil(() -> test.assertTrue(desk.tone() == Tone.RINGING, "push buttons"))
                .thenExecute(() -> {
                    ApiTests.sawOneCall(test, rotary.link().id(), CallEvent.Kind.LANDLINE, anna);
                    test.assertTrue(ApiTests.events(desk.link().id()).isEmpty(), "who is called has no events");
                    test.assertTrue(rotary.link().id().equals(TactCraftApi.line(level, rotary.getBlockPos())), "the name of the line");
                    ApiTests.REFUSED.add(desk.link().id());
                    emptyHand(anna);
                    click(anna, rotary.getBlockPos(), Direction.UP, 0.4);
                })
                .thenWaitUntil(() -> test.assertFalse(desk.isHeldBy(bohdan), "another mod refuses the call"))
                .thenExecute(() -> {
                    test.assertTrue(ApiTests.events(desk.link().id()).size() == 1, "events: " + ApiTests.events(desk.link().id()));
                    leave(test, anna);
                    leave(test, bohdan);
                })
                .thenWaitUntil(() -> test.assertBlockProperty(ComputerTests.POS.above(3), PhoneBlock.OFF_HOOK, false))
                .thenSucceed();
    }

    private static PhoneBlockEntity place(ServerPlayer player, BlockPos pos, DeferredBlock<PhoneBlock> phone, Direction facing) {
        player.level().setBlockAndUpdate(pos, phone.get().defaultBlockState().setValue(PhoneBlock.FACING, facing));
        return (PhoneBlockEntity) player.level().getBlockEntity(pos);
    }

    private static void press(ServerPlayer player, PhoneBlockEntity phone, PhoneBlock.Kind kind, String number) {
        Direction facing = phone.getBlockState().getValue(PhoneBlock.FACING);
        for (char key : number.toCharArray()) {
            clickAt(player, phone.getBlockPos(), facing, PhoneKeys.middle(kind, facing, key));
        }
    }

    /** From a payphone to a wall telephone: no coin, no call; what is not used comes back. */
    @GameTest(template = "empty", timeoutTicks = 12_000)
    public static void payphoneTakesCoins(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = test.absolutePos(ComputerTests.POS);
        ServerPlayer anna = enter(test), bohdan = enter(test);
        PcCaseBlockEntity pc = computer(anna, at, Registry.FLOPPY_PBX);
        ExchangeBlockEntity exchange = exchange(anna, at.west());
        if (TestPower.exists()) {
            TestPower.unplug(level, at, Direction.NORTH, 1);
            TestPower.plugIn(level, at, Direction.NORTH, 1, exchange.getBlockPos());
        }
        hold(anna, Registry.SERIAL_CABLE);
        click(anna, exchange.getBlockPos(), Direction.SOUTH, 0.2);
        click(anna, at, Direction.SOUTH, 0.2);
        PhoneBlockEntity pay = place(anna, at.west().above(2), Registry.PAYPHONE, Direction.EAST);
        PhoneBlockEntity wall = place(anna, at.above(3), Registry.PHONE_WALL, Direction.SOUTH);
        wire(anna, pay, exchange, 0);
        wire(bohdan, wall, exchange, 1);

        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(pc.mains().isPresent() && exchange.isOn(), "no power"))
                .thenExecute(() -> pc.togglePower(anna))
                .thenWaitUntil(() -> see(test, pc, "Press any key"))
                .thenExecute(() -> type(pc, 0x01, 0x81))
                .thenWaitUntil(() -> see(test, pc, "A:\\>"))
                .thenExecute(() -> startSecondDrive(pc, "pbx"))
                .thenWaitUntil(() -> see(test, pc, "The exchange is ready"))
                .thenExecute(() -> click(anna, pay.getBlockPos(), Direction.NORTH, 0.1))
                .thenWaitUntil(() -> test.assertTrue(pay.tone() == Tone.DIAL, "no dial tone"))
                .thenExecute(() -> press(anna, pay, PhoneBlock.Kind.PAY, "102"))
                .thenIdle(40)
                .thenExecute(() -> {
                    test.assertTrue(pay.tone() == Tone.DIAL, "it should want a coin");
                    anna.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(PhoneBlockEntity.COIN, 3));
                    click(anna, pay.getBlockPos(), Direction.NORTH, 0.1);
                    click(anna, pay.getBlockPos(), Direction.NORTH, 0.1);
                    test.assertTrue(anna.getMainHandItem().getCount() == 1, "it should take two coins");
                    press(anna, pay, PhoneBlock.Kind.PAY, "102");
                })
                .thenWaitUntil(() -> test.assertTrue(pay.tone() == Tone.RINGING, "it should ring"))
                .thenExecute(() -> {
                    test.assertTrue(pay.coinsEarned() == 0, "nobody has answered yet");
                    click(bohdan, wall.getBlockPos(), Direction.WEST, 0.1);
                })
                .thenWaitUntil(() -> test.assertTrue(anna.getUUID().equals(Conversations.listener(bohdan.getUUID())), "they should talk"))
                .thenExecute(() -> {
                    test.assertTrue(pay.coinsEarned() == 1, "the first coin pays");
                    emptyHand(anna);
                    click(anna, pay.getBlockPos(), Direction.NORTH, 0.1);
                    test.assertTrue(anna.getInventory().countItem(PhoneBlockEntity.COIN) == 1, "the second comes back");
                    anna.getInventory().clearContent();
                    hold(anna, Registry.SCREWDRIVER);
                    click(anna, pay.getBlockPos(), Direction.NORTH, 0.1);
                    test.assertTrue(anna.getInventory().countItem(PhoneBlockEntity.COIN) == 1 && pay.exchangePos() != null, "the box");
                })
                .thenWaitUntil(() -> test.assertTrue(wall.tone() == Tone.BUSY, "Bohdan should notice"))
                .thenExecute(() -> click(bohdan, wall.getBlockPos(), Direction.WEST, 0.1))
                .thenIdle(30)
                .thenExecute(() -> click(bohdan, wall.getBlockPos(), Direction.WEST, 0.1))
                .thenWaitUntil(() -> test.assertTrue(wall.tone() == Tone.DIAL, "no dial tone for Bohdan"))
                .thenExecute(() -> press(bohdan, wall, PhoneBlock.Kind.WALL, "101"))
                .thenWaitUntil(() -> test.assertTrue(wall.tone() == Tone.RINGING, "the keys on the wall"))
                .thenExecute(() -> click(bohdan, wall.getBlockPos(), Direction.WEST, 0.1))
                .thenIdle(30)
                .thenExecute(() -> {
                    ApiTests.sawOneCall(test, pay.link().id(), CallEvent.Kind.PAYPHONE, anna);
                    ApiTests.FREE.add(pay.link().id());
                    emptyHand(anna);
                    click(anna, pay.getBlockPos(), Direction.NORTH, 0.1);
                })
                .thenWaitUntil(() -> test.assertTrue(pay.tone() == Tone.DIAL, "no dial tone without coins"))
                .thenExecute(() -> press(anna, pay, PhoneBlock.Kind.PAY, "102"))
                .thenWaitUntil(() -> test.assertTrue(pay.tone() == Tone.RINGING, "another mod has made it free"))
                .thenExecute(() -> {
                    leave(test, anna);
                    leave(test, bohdan);
                })
                .thenSucceed();
    }

    static PcCaseBlockEntity computer(ServerPlayer player, BlockPos at, DeferredItem<FloppyItem> software) {
        PcCaseBlockEntity pc = TestComputer.build(player.level(), at, Direction.NORTH, false);
        TestComputer.put(pc, 10, Registry.CARD_SERIAL);
        pc.parts().setStackInSlot(9, ItemStack.EMPTY);
        pc.parts().setStackInSlot(14, ItemStack.EMPTY);
        TestComputer.put(pc, CaseInventory.FIRST_DRIVE + 1, Registry.FLOPPY_DRIVE_360K);
        pc.insertFloppy(player, Registry.FLOPPY_FREEDOS.toStack(), 0);
        pc.insertFloppy(player, software.toStack(), 1);
        return pc;
    }

    private static PhoneModemBlockEntity modem(ServerPlayer player, BlockPos pos, ExchangeBlockEntity exchange, int line) {
        player.level().setBlockAndUpdate(pos, Registry.PHONE_MODEM.get().defaultBlockState());
        PhoneModemBlockEntity modem = (PhoneModemBlockEntity) player.level().getBlockEntity(pos);
        hold(player, Registry.PHONE_CABLE);
        click(player, pos, Direction.UP, 0.2);
        clickAt(player, exchange.getBlockPos(), Direction.NORTH, ExchangeSockets.socket(Direction.NORTH, line));
        if (!player.getMainHandItem().isEmpty() || !pos.equals(exchange.device(line))) {
            throw new IllegalStateException("no line " + line);
        }
        return modem;
    }

    private static void command(PhoneModemBlockEntity modem, String text) {
        modem.receive(0, text.chars().mapToObj(c -> SerialEvent.data(0, c, 12, SerialEvent.FORMAT_8N1)).toList());
    }

    static void startSecondDrive(PcCaseBlockEntity pc, String program) {
        type(pc, "b");
        type(pc, 0x2A, 0x27, 0xA7, 0xAA);  // a colon
        type(pc, program + "\r");
    }

    /** COMM calls a modem that answers by itself. Then somebody calls it with a telephone and hears it whistle. */
    @GameTest(template = "empty", timeoutTicks = 12_000)
    public static void computersCallEachOther(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = test.absolutePos(ComputerTests.POS), upper = at.above(2);
        ServerPlayer player = enter(test);
        PcCaseBlockEntity pbx = computer(player, at, Registry.FLOPPY_PBX), comm = computer(player, upper, Registry.FLOPPY_COMM);
        ExchangeBlockEntity exchange = exchange(player, at.west());
        PhoneModemBlockEntity calling = modem(player, upper.west(), exchange, 0), answering = modem(player, at.west().above(3), exchange, 1);
        PhoneBlockEntity desk = phone(player, at.west().above(), false, Direction.NORTH);
        wire(player, desk, exchange, 2);
        if (TestPower.exists()) {
            TestPower.unplug(level, at, Direction.NORTH, 1);
            TestPower.plugIn(level, at, Direction.NORTH, 1, exchange.getBlockPos());
            TestPower.unplug(level, upper, Direction.NORTH, 1);
            TestPower.plugIn(level, upper, Direction.NORTH, 1, calling.getBlockPos());
            TestPower.connect(level, at.above(4), Direction.NORTH, answering.getBlockPos());
        }
        for (var end : new BlockPos[][] {{exchange.getBlockPos(), at}, {calling.getBlockPos(), upper}}) {
            hold(player, Registry.SERIAL_CABLE);
            click(player, end[0], Direction.SOUTH, 0.2);
            click(player, end[1], Direction.SOUTH, 0.2);
            test.assertTrue(player.getMainHandItem().isEmpty(), "no serial cable");
        }

        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(pbx.mains().isPresent() && comm.mains().isPresent() && exchange.isOn()
                        && answering.linesFrom(0) != 0 && calling.linesFrom(0) != 0, "no power"))
                .thenExecute(() -> {
                    pbx.togglePower(player);
                    comm.togglePower(player);
                    command(answering, "ATS0=1\r");
                })
                .thenWaitUntil(() -> {
                    see(test, pbx, "Press any key");
                    see(test, comm, "Press any key");
                })
                .thenExecute(() -> {
                    type(pbx, 0x01, 0x81);
                    type(comm, 0x01, 0x81);
                })
                .thenWaitUntil(() -> {
                    see(test, pbx, "A:\\>");
                    see(test, comm, "A:\\>");
                })
                .thenExecute(() -> {
                    startSecondDrive(pbx, "pbx");
                    startSecondDrive(comm, "comm");
                })
                .thenWaitUntil(() -> {
                    see(test, pbx, "The exchange is ready");
                    see(test, comm, "OK");
                })
                .thenExecute(() -> type(comm, "atdt102\r"))
                .thenWaitUntil(() -> see(test, comm, "CONNECT 9600"))
                .thenExecute(() -> {
                    test.assertTrue(answering.hasCarrier() && (answering.linesFrom(0) & SerialEvent.DCD) != 0, "no carrier");
                    command(answering, "hello from afar");
                })
                .thenWaitUntil(() -> see(test, comm, "hello from afar"))
                .thenExecute(() -> {
                    emptyHand(player);
                    hold(player, Registry.SCREWDRIVER);
                    click(player, calling.getBlockPos(), Direction.UP, 0.2);
                    test.assertTrue(calling.exchangePos() == null && calling.cable(0) != null, "the telephone cable comes off first");
                    var events = ApiTests.events(calling.link().id());
                    test.assertTrue(events.getFirst() instanceof CallEvent.Connected first && first.caller().kind() == CallEvent.Kind.MODEM
                            && ApiTests.events(answering.link().id()).isEmpty(), "events: " + events);
                })
                .thenWaitUntil(() -> {
                    see(test, comm, "NO CARRIER");
                    test.assertFalse(answering.hasCarrier(), "the other one should notice");
                    test.assertTrue(ApiTests.events(calling.link().id()).getLast() instanceof CallEvent.Ended, "the call is over");
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    emptyHand(player);
                    click(player, desk.getBlockPos(), Direction.UP, 0.4);
                })
                .thenWaitUntil(() -> test.assertTrue(desk.tone() == Tone.DIAL, "no dial tone"))
                .thenExecute(() -> dial(player, desk, "102"))
                .thenWaitUntil(() -> test.assertTrue(desk.tone() == Tone.CARRIER, "it should whistle"))
                .thenExecute(() -> {
                    level.destroyBlock(answering.getBlockPos(), false);
                    test.assertTrue(exchange.device(1) == null, "the modem is gone");
                    leave(test, player);
                })
                .thenSucceed();
    }

    /** The mains are gone: first our batteries in the cabinet beside it keep the exchange on, then a battery block of VoltCraft. */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "batteryCabinet")
    public static void batteryCabinetFeedsTheExchange(GameTestHelper test) {
        ServerPlayer player = enter(test);
        BlockPos at = test.absolutePos(new BlockPos(1, 1, 0)), cabinet = at.east();
        ExchangeBlockEntity exchange = exchange(player, at);
        BatteryCabinetBlockEntity battery = MobileTests.place(test.getLevel(), cabinet, Registry.BATTERY_CABINET, Direction.NORTH);
        if (!TestPower.exists()) {
            leave(test, player);
            test.succeed();
            return;
        }
        test.startSequence()
                .thenIdle(40)
                .thenExecute(() -> {
                    test.assertFalse(exchange.isOn(), "works without power");
                    hold(player, Registry.EXCHANGE_BATTERY);
                    click(player, cabinet, Direction.NORTH, 0.5);
                    test.assertTrue(player.getMainHandItem().isEmpty() && battery.batteries() == 1, "the battery should go in");
                })
                .thenWaitUntil(() -> test.assertTrue(exchange.isOn(), "the cabinet gives nothing"))
                .thenIdle(5)
                .thenExecute(() -> {
                    hold(player, Registry.SCREWDRIVER);
                    click(player, cabinet, Direction.NORTH, 0.5);
                    test.assertTrue(player.getInventory().countItem(Registry.EXCHANGE_BATTERY.get()) == 1 && battery.batteries() == 0, "the battery should be back");
                })
                .thenWaitUntil(() -> test.assertFalse(exchange.isOn(), "still on"))
                .thenExecute(() -> TestPower.connectBattery(test.getLevel(), cabinet))
                .thenWaitUntil(() -> test.assertTrue(exchange.isOn(), "the battery block gives nothing"))
                .thenIdle(20)
                .thenExecute(() -> {
                    test.assertTrue(exchange.isOn() && battery.mains().watts() > 5, "watts: " + battery.mains().watts());
                    emptyHand(player);
                    leave(test, player);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty")
    public static void exchangeComesApart(GameTestHelper test) {
        ServerPlayer player = enter(test);
        BlockPos at = test.absolutePos(ComputerTests.POS);
        ExchangeBlockEntity exchange = exchange(player, at);
        PhoneBlockEntity one = phone(player, at.above(), true, Direction.NORTH), two = phone(player, at.above(2), false, Direction.WEST);
        wire(player, one, exchange, 3);
        wire(player, two, exchange, 5);
        hold(player, Registry.PHONE_CABLE);
        clickAt(player, at, Direction.NORTH, ExchangeSockets.socket(Direction.NORTH, 5));
        test.assertFalse(player.getMainHandItem().isEmpty(), "line 6 is taken");
        hold(player, Registry.EXCHANGE_BATTERY);
        click(player, at, Direction.SOUTH, 0.5);
        test.assertTrue(player.getMainHandItem().isEmpty(), "the battery should go in");

        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(exchange.isOn(), "with VoltCraft the battery alone should do"))
                .thenExecute(() -> {
                    hold(player, Registry.SCREWDRIVER);
                    clickAt(player, at, Direction.NORTH, ExchangeSockets.socket(Direction.NORTH, 3));
                    test.assertTrue(one.exchangePos() == null && exchange.device(3) == null, "line 4 should be off");
                    test.assertTrue(player.getInventory().countItem(Registry.PHONE_CABLE.get()) == 1, "its cable should be back");
                    click(player, at, Direction.SOUTH, 0.5);
                    test.assertTrue(player.getInventory().countItem(Registry.EXCHANGE_BATTERY.get()) == 1, "the battery should be back");
                    emptyHand(player);
                    click(player, two.getBlockPos(), Direction.UP, 0.4);
                    test.getLevel().destroyBlock(two.getBlockPos(), false);
                    test.assertTrue(exchange.device(5) == null, "the telephone is gone");
                    test.assertTrue(test.getLevel().getBlockState(at.above(2)).isAir(), "it must not come back");
                    leave(test, player);
                })
                .thenSucceed();
    }
}
