package tactcraft.mod.test;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import tactcraft.emulator.Activity;
import tactcraft.emulator.IoPort;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.CaseBack;
import tactcraft.mod.block.CaseFront;
import tactcraft.mod.block.MonitorBlockEntity;
import tactcraft.mod.block.PcCaseBlock;
import tactcraft.mod.block.ComputerHost;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.block.RackServer;
import tactcraft.mod.block.PeripheralBlockEntity.Port;
import tactcraft.mod.block.RadioModemBlockEntity;
import tactcraft.mod.block.SerialPeer;
import tactcraft.mod.block.SerialPorts;
import tactcraft.mod.computer.Battery;
import tactcraft.mod.computer.CaseHeat;
import tactcraft.mod.computer.CaseInventory;
import tactcraft.mod.computer.CaseType;
import tactcraft.mod.computer.HardwareCheck;

@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class ComputerTests {
    static final BlockPos POS = new BlockPos(2, 1, 2);
    private static final int F8 = 0x42;
    /** The test server ticks faster than real time while computers run on other threads, so be generous. */
    static final int PATIENCE = 60_000;

    static PcCaseBlockEntity build(GameTestHelper test) {
        return TestComputer.build(test.getLevel(), test.absolutePos(POS), Direction.NORTH, false);
    }

    /** Presses the switch as soon as there is power. */
    static GameTestSequence switchOn(GameTestHelper test, PcCaseBlockEntity computer) {
        return test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(computer.mains().isPresent(), "no power"))
                .thenExecute(() -> {
                    computer.togglePower(test.makeMockPlayer(GameType.SURVIVAL));
                    test.assertTrue(computer.isOn(), "should be on");
                });
    }

    static void see(GameTestHelper test, ComputerHost computer, String text) {
        test.assertTrue(TestComputer.text(computer).contains(text), "no \"" + text + "\" on the screen:\n" + TestComputer.text(computer).replaceAll("(.{80})", "$1\n").replaceAll(" +\n", "\n").strip());
    }

    @GameTest(template = "empty", timeoutTicks = PATIENCE)
    public static void bootsAndAsksForASystem(GameTestHelper test) {
        PcCaseBlockEntity computer = build(test);
        switchOn(test, computer)
                .thenExecute(() -> test.assertBlockProperty(POS, PcCaseBlock.ON, true))
                .thenWaitUntil(() -> {
                    see(test, computer, "640 KB OK");
                    see(test, computer, "Hard disk C:      20 MB");
                    see(test, computer, "No operating system");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = PATIENCE)
    public static void installerFloppyBoots(GameTestHelper test) {
        PcCaseBlockEntity computer = build(test);
        Player player = test.makeMockPlayer(GameType.SURVIVAL);
        computer.insertFloppy(player, Registry.FLOPPY_FREEDOS.toStack(), -1);
        test.assertBlockProperty(POS, PcCaseBlock.DISK, true);
        switchOn(test, computer).thenWaitUntil(() -> see(test, computer, "Step 1 of 3")).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = PATIENCE)
    public static void continuesAfterSleeping(GameTestHelper test) {
        PcCaseBlockEntity computer = build(test);
        switchOn(test, computer)
                .thenWaitUntil(() -> see(test, computer, "Press F8"))
                .thenExecute(() -> {
                    computer.key(F8);
                    computer.key(F8 | 0x80);
                })
                .thenWaitUntil(() -> see(test, computer, "4. Hard disk D:"))
                .thenExecute(() -> {
                    computer.sleep();
                    test.assertTrue(computer.frame() == null, "should be asleep");
                })
                .thenWaitUntil(() -> test.assertTrue(computer.frame() != null, "should wake"))
                .thenExecute(() -> see(test, computer, "4. Hard disk D:"))
                .thenSucceed();
    }

    @GameTest(template = "empty")
    public static void refusesToStartWithoutMemory(GameTestHelper test) {
        PcCaseBlockEntity computer = build(test);
        for (int slot = 3; slot <= 6; slot++) {
            computer.parts().setStackInSlot(slot, ItemStack.EMPTY);
        }
        refuses(test, computer);
    }

    private static void refuses(GameTestHelper test, PcCaseBlockEntity computer) {
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(computer.mains().isPresent(), "no power"))
                .thenExecute(() -> {
                    computer.togglePower(test.makeMockPlayer(GameType.SURVIVAL));
                    test.assertFalse(computer.isOn(), "should stay off");
                })
                .thenSucceed();
    }

    /** The disk takes most while it starts, the floppy drive only while it turns. */
    @GameTest(template = "empty")
    public static void takesPowerForWhatItDoes(GameTestHelper test) {
        CaseInventory parts = build(test).parts();
        int[] drives = {0, -1};
        double idle = parts.load(Activity.IDLE, drives, false);
        double starting = parts.load(Activity.IDLE, drives, true);
        double floppy = parts.load(new Activity(0, 1, false), drives, false);
        double all = parts.load(new Activity(1, 1, true), drives, false);
        test.assertTrue(starting - idle == 18, "spinning up adds " + (starting - idle));
        test.assertTrue(floppy - idle == 9, "the floppy motor adds " + (floppy - idle));
        test.assertTrue(all > floppy + 3 && all < parts.peakLoad(), "everything at once: " + all);
        parts.setStackInSlot(CaseInventory.FIRST_DRIVE, ItemStack.EMPTY);
        test.assertTrue(parts.load(Activity.IDLE, drives, false) == idle - 3, "no drive, no power");
        test.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = PATIENCE)
    public static void computerSettlesAfterStarting(GameTestHelper test) {
        PcCaseBlockEntity computer = build(test);
        double[] start = {0};
        switchOn(test, computer)
                .thenExecuteAfter(5, () -> start[0] = computer.watts())
                .thenWaitUntil(() -> see(test, computer, "No operating system"))
                .thenExecuteAfter(120, () -> {
                    // 59.5 W of parts through a supply that wastes 30 %. The monitor has its own cord.
                    double idle = computer.watts();
                    test.assertTrue(Math.abs(idle - 59.5 / 0.7) < 4, "idle " + idle + " W");
                    test.assertTrue(start[0] > idle + 10, "start " + start[0] + " W, idle " + idle + " W");
                })
                .thenSucceed();
    }

    private static MonitorBlockEntity monitor(GameTestHelper test) {
        return (MonitorBlockEntity) test.getLevel().getBlockEntity(test.absolutePos(POS.above()));
    }

    @GameTest(template = "empty", timeoutTicks = PATIENCE)
    public static void monitorHasItsOwnPlug(GameTestHelper test) {
        PcCaseBlockEntity computer = build(test);
        BlockPos pcCase = test.absolutePos(POS);
        test.assertFalse(monitor(test).isLit(), "dark while the computer is off");
        if (!TestPower.exists()) {
            switchOn(test, computer).thenWaitUntil(() -> test.assertTrue(monitor(test).isLit(), "dark")).thenSucceed();
            return;
        }
        switchOn(test, computer)
                .thenWaitUntil(() -> see(test, computer, "No operating system"))
                .thenExecuteAfter(20, () -> {
                    test.assertTrue(monitor(test).isLit(), "should be on");
                    double watts = monitor(test).mains().watts();
                    test.assertTrue(Math.abs(watts - 25) < 2, "takes " + watts + " W");
                    TestPower.unplug(test.getLevel(), pcCase, Direction.NORTH, 1);
                })
                .thenWaitUntil(() -> test.assertFalse(monitor(test).isLit(), "on without a plug"))
                .thenExecute(() -> {
                    test.assertTrue(computer.isOn() && computer.frame() != null, "the computer has its own plug");
                    TestPower.plugIn(test.getLevel(), pcCase, Direction.NORTH, 1, pcCase.above());
                })
                .thenWaitUntil(() -> test.assertTrue(monitor(test).isLit(), "still dark"))
                .thenExecute(() -> TestPower.unplug(test.getLevel(), pcCase, Direction.NORTH, 0))
                .thenWaitUntil(() -> test.assertFalse(computer.isOn(), "on without a plug"))
                .thenWaitUntil(() -> test.assertFalse(monitor(test).isLit(), "nothing to show"))
                .thenSucceed();
    }

    static void click(ServerPlayer player, BlockPos pos, Direction side, double height) {
        click(player, pos, side, 8, 16 * height);
    }

    /** @param x pixels from the viewer's right, as in a model that faces north */
    static void click(ServerPlayer player, BlockPos pos, Direction side, double x, double y) {
        Direction left = side.getAxis().isVertical() ? Direction.EAST : side.getClockWise();
        Vec3 at = Vec3.atBottomCenterOf(pos).add(left.getStepX() * (x - 8) / 16 + side.getStepX() * 0.5, y / 16,
                left.getStepZ() * (x - 8) / 16 + side.getStepZ() * 0.5);
        player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(at, side, pos, false));
    }

    /** A player next to the computer. Leave with {@link #leave}. */
    @SuppressWarnings("removal")
    static ServerPlayer enter(GameTestHelper test) {
        ServerPlayer player = test.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.moveTo(Vec3.atBottomCenterOf(test.absolutePos(POS.west())));
        return player;
    }

    static void leave(GameTestHelper test, ServerPlayer player) {
        player.discard();
        test.getLevel().getServer().getPlayerList().remove(player);
    }

    @GameTest(template = "empty")
    public static void sneakingTakesTheRightMainsPlug(GameTestHelper test) {
        build(test);
        if (!TestPower.exists()) {
            test.succeed();
            return;
        }
        BlockPos pos = test.absolutePos(POS), socket = TestPower.socketOf(pos, Direction.NORTH);
        ServerPlayer player = enter(test);
        player.setShiftKeyDown(true);
        click(player, pos, Direction.WEST, 0.6);  // the monitor reaches down into the block of the case
        test.assertTrue(TestPower.plugged(test.getLevel(), pos, Direction.NORTH, 1) == null, "the monitor is still plugged in");
        test.assertTrue(pos.equals(TestPower.plugged(test.getLevel(), pos, Direction.NORTH, 0)), "wrong plug");
        player.getInventory().clearContent();
        click(player, pos, Direction.WEST, 0.2);
        test.assertTrue(TestPower.plugged(test.getLevel(), pos, Direction.NORTH, 0) == null, "the computer is still plugged in");
        player.setShiftKeyDown(false);
        BlockPos device = pos;
        if (TestPower.hasCords()) {
            test.assertTrue(ItemStack.isSameItem(player.getMainHandItem(), TestPower.cord(true)), "the cord should come back");
            player.setItemInHand(InteractionHand.MAIN_HAND, TestPower.cord(false));
            click(player, pos, Direction.WEST, 0.2);
            click(player, socket, Direction.UP, 0.1);
            test.assertFalse(player.getMainHandItem().isEmpty(), "a metal case needs an earthed cord");
            player.setItemInHand(InteractionHand.MAIN_HAND, TestPower.cord(true));
            click(player, pos, Direction.WEST, 0.6);
            device = pos.above();
        }
        click(player, socket, Direction.UP, 0.1);
        test.assertTrue(device.equals(TestPower.plugged(test.getLevel(), pos, Direction.NORTH, 0))
                || device.equals(TestPower.plugged(test.getLevel(), pos, Direction.NORTH, 1)), "the plug should go in");
        leave(test, player);
        test.succeed();
    }

    /** The lever makes the floppy stick out, the next click takes it. Only the switch switches. */
    @GameTest(template = "empty")
    public static void frontHasButtons(GameTestHelper test) {
        PcCaseBlockEntity computer = build(test);
        TestComputer.put(computer, CaseInventory.FIRST_DRIVE + 1, Registry.FLOPPY_DRIVE_360K);
        BlockPos pos = test.absolutePos(POS);
        ServerPlayer player = enter(test);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(computer.mains().isPresent(), "no power"))
                .thenExecute(() -> {
                    player.setItemInHand(InteractionHand.MAIN_HAND, Registry.FLOPPY_BLANK.toStack());
                    click(player, pos, Direction.NORTH, 12, 2.5);
                    test.assertTrue(computer.drive(1) == CaseFront.Drive.LOADED && computer.drive(0) == CaseFront.Drive.EMPTY,
                            "should go into the drive it was pointed at");
                    test.assertTrue(player.getMainHandItem().isEmpty(), "the floppy is still in the hand");
                    click(player, pos, Direction.NORTH, 12, 2.5);
                    test.assertTrue(computer.drive(1) == CaseFront.Drive.LOADED, "it does not come out by pulling");
                    click(player, pos, Direction.NORTH, 10.5, 1.6);
                    test.assertTrue(computer.drive(1) == CaseFront.Drive.EJECTED, "the lever should eject it");
                    test.assertTrue(computer.parts().readableFloppy(1).isEmpty(), "still readable");
                    var saved = computer.parts().serializeNBT(test.getLevel().registryAccess());
                    CaseInventory loaded = new CaseInventory(CaseType.XT);
                    loaded.deserializeNBT(test.getLevel().registryAccess(), saved);
                    test.assertTrue(loaded.isEjected(1) && !loaded.isEjected(0), "should be saved");
                    click(player, pos, Direction.NORTH, 12, 2.5);
                    test.assertTrue(computer.drive(1) == CaseFront.Drive.EMPTY && player.getMainHandItem().is(Registry.FLOPPY_BLANK.get()),
                            "should be in the hand");
                    player.getInventory().clearContent();
                    click(player, pos, Direction.NORTH, 5, 3.3);
                    click(player, pos, Direction.WEST, 0.2);
                    test.assertFalse(computer.isOn(), "only the switch switches");
                    click(player, pos, Direction.NORTH, 14.5, 1.7);
                    test.assertTrue(computer.isOn(), "the switch");
                    leave(test, player);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = PATIENCE)
    public static void monitorAndKeyboardNeedCables(GameTestHelper test) {
        PcCaseBlockEntity computer = build(test);
        BlockPos pos = test.absolutePos(POS), top = pos.above(), keys = pos.north();
        ServerPlayer player = enter(test);
        switchOn(test, computer)
                .thenWaitUntil(() -> test.assertTrue(monitor(test).isLit(), "blocks of old worlds connect themselves"))
                .thenExecute(() -> {
                    test.assertTrue(computer.device(Port.KEYBOARD) != null, "also the keyboard");
                    player.setItemInHand(InteractionHand.MAIN_HAND, Registry.SCREWDRIVER.toStack());
                    click(player, top, Direction.WEST, 0.1);
                    test.assertTrue(monitor(test).hostPos() == null, "the screwdriver should take the cable off");
                    test.assertTrue(player.getInventory().contains(Registry.VIDEO_CABLE.toStack()), "no cable");
                })
                .thenWaitUntil(() -> test.assertFalse(monitor(test).isLit(), "a picture without a cable"))
                .thenExecute(() -> {
                    player.getInventory().clearContent();
                    player.setItemInHand(InteractionHand.MAIN_HAND, Registry.VIDEO_CABLE.toStack());
                    click(player, pos, Direction.WEST, 0.2);
                    click(player, top, Direction.WEST, 0.1);
                    test.assertTrue(pos.equals(monitor(test).hostPos()), "the cable should connect them");
                    test.assertTrue(player.getMainHandItem().isEmpty(), "the cable is used up");
                    player.setShiftKeyDown(true);
                    click(player, keys, Direction.UP, 0.1);
                    player.setShiftKeyDown(false);
                    test.assertTrue(computer.device(Port.KEYBOARD) == null, "the plug is in the hand");
                    click(player, pos, Direction.WEST, 0.2);
                    test.assertTrue(keys.equals(computer.device(Port.KEYBOARD)), "the plug should go in");
                    test.assertTrue(computer.isOn(), "plugging in is not pressing");
                    leave(test, player);
                })
                .thenWaitUntil(() -> test.assertTrue(monitor(test).isLit(), "still dark"))
                .thenExecute(() -> test.destroyBlock(POS))
                .thenWaitUntil(() -> test.assertItemEntityPresent(Registry.VIDEO_CABLE.get(), POS.above(), 3))
                .thenSucceed();
    }

    /** Two computers, a cable and TERM from the installer floppy. */
    @GameTest(template = "empty", timeoutTicks = 20_000)
    public static void computersTalkOverASerialCable(GameTestHelper test) {
        PcCaseBlockEntity a = build(test);
        BlockPos posA = test.absolutePos(POS), posB = posA.above(2);
        PcCaseBlockEntity b = TestComputer.build(test.getLevel(), posB, Direction.NORTH, false);
        ServerPlayer player = enter(test);
        player.setItemInHand(InteractionHand.MAIN_HAND, Registry.SERIAL_CABLE.toStack());
        click(player, posA, Direction.WEST, 0.2);
        click(player, posB, Direction.WEST, 0.2);
        test.assertFalse(player.getMainHandItem().isEmpty(), "there is no port without a card");
        TestComputer.put(a, CaseInventory.MORE_CARDS + 2, Registry.CARD_SERIAL);
        TestComputer.put(b, 10, Registry.CARD_SERIAL);
        click(player, posA, Direction.WEST, 0.2);
        click(player, posB, Direction.WEST, 0.2);
        test.assertTrue(player.getMainHandItem().isEmpty() && new SerialPeer.End(posB, 3).equals(a.serial().cable(7)), "not connected");
        a.insertFloppy(player, Registry.FLOPPY_FREEDOS.toStack(), -1);
        b.insertFloppy(player, Registry.FLOPPY_FREEDOS.toStack(), -1);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(a.mains().isPresent() && b.mains().isPresent(), "no power"))
                .thenExecute(() -> {
                    a.togglePower(player);
                    b.togglePower(player);
                })
                .thenWaitUntil(() -> {
                    see(test, a, "Press any key");
                    see(test, b, "Press any key");
                })
                .thenIdle(10)  // DOS begins to wait for the key only after this text
                .thenExecute(() -> {
                    for (PcCaseBlockEntity computer : new PcCaseBlockEntity[] {a, b}) {
                        type(computer, 0x1D, 0x2E, 0xAE, 0x9D);  // Ctrl+C
                    }
                })
                .thenWaitUntil(() -> {
                    see(test, a, "Terminate batch");
                    see(test, b, "Terminate batch");
                })
                .thenExecute(() -> {
                    for (PcCaseBlockEntity computer : new PcCaseBlockEntity[] {a, b}) {
                        type(computer, 0x15, 0x95, 0x14, 0x94, 0x12, 0x92, 0x13, 0x93, 0x32, 0xB2, 0x1C, 0x9C);  // y term
                    }
                })
                .thenWaitUntil(() -> {
                    see(test, a, "connected to COM1");
                    see(test, b, "connected to COM1");
                })
                .thenExecute(() -> type(a, 0x23, 0xA3, 0x17, 0x97))  // hi
                .thenWaitUntil(() -> see(test, b, "hi  "))
                .thenExecute(() -> {
                    player.setItemInHand(InteractionHand.MAIN_HAND, Registry.SCREWDRIVER.toStack());
                    clickPort(player, posB, 3);
                    test.assertTrue(a.serial().cable(7) == null && b.serial().cable(3) == null, "still connected");
                    test.assertTrue(player.getInventory().contains(Registry.SERIAL_CABLE.toStack()), "no cable");
                    leave(test, player);
                })
                .thenSucceed();
    }

    /** At the middle of a bracket at the back. */
    static void clickPort(ServerPlayer player, BlockPos pos, int position) {
        CaseType type = ((PcCaseBlock) player.level().getBlockState(pos).getBlock()).type();
        boolean several = player.level().getBlockEntity(pos) instanceof PcCaseBlockEntity computer && computer.serial().hasSeveral(position);
        Vec3 middle = CaseBack.outline(type, position, several).getCenter();
        click(player, pos, Direction.SOUTH, 16 - middle.x, middle.y);
    }

    /** Plugs go where they are pointed, only into ports that they fit, and out with their card. */
    /** A card with four COM ports beside a card with one. Its sockets need another plug. */
    @GameTest(template = "empty")
    public static void aCardWithFourPorts(GameTestHelper test) {
        PcCaseBlockEntity computer = build(test);
        BlockPos pos = test.absolutePos(POS), box = pos.west();
        ServerPlayer player = enter(test);
        TestComputer.put(computer, 10, Registry.CARD_SERIAL);
        TestComputer.put(computer, 11, Registry.CARD_MULTI_SERIAL);
        test.assertTrue(HardwareCheck.serialPorts(computer.parts()).equals(List.of(IoPort.COM1, IoPort.COM5, IoPort.COM6, IoPort.COM7, IoPort.COM8)), "ports");
        test.getLevel().setBlockAndUpdate(box, Registry.RADIO_MODEM.get().defaultBlockState());
        SerialPorts ports = computer.serial();
        int third = CaseBack.place(4, 2);
        test.assertTrue(ports.number(3) == 1 && ports.number(4) == 5 && ports.number(third) == 7 && ports.number(CaseBack.place(3, 1)) == 0, "numbers");
        player.setItemInHand(InteractionHand.MAIN_HAND, Registry.SERIAL_CABLE.toStack());
        click(player, box, Direction.UP, 0.2);
        clickPort(player, pos, third);
        test.assertTrue(ports.cable(third) == null, "DB-25 into RJ-45");
        player.getInventory().add(Registry.SERIAL_RJ45_CABLE.toStack());
        clickPort(player, pos, third);
        test.assertTrue(ports.cable(third) != null && ports.cable(4) == null && player.getMainHandItem().isEmpty()
                && !player.getInventory().contains(Registry.SERIAL_RJ45_CABLE.toStack()), "not connected");
        var tag = computer.saveWithoutMetadata(test.getLevel().registryAccess());
        computer.loadWithComponents(tag, test.getLevel().registryAccess());
        test.assertTrue(ports.cable(third) != null && ports.hasAdapter(third) && ports.free() == 3, "forgotten");
        player.setItemInHand(InteractionHand.MAIN_HAND, Registry.SCREWDRIVER.toStack());
        clickPort(player, pos, third);
        clickPort(player, pos, third);
        test.assertTrue(player.getInventory().contains(Registry.SERIAL_RJ45_CABLE.toStack())
                && player.getInventory().contains(Registry.SERIAL_CABLE.toStack()), "both should come back");
        test.succeed();
    }

    /** The sockets of the motherboard are none, wherever somebody points. */
    @GameTest(template = "empty")
    public static void onlyBracketsAreCards(GameTestHelper test) {
        PcCaseBlockEntity computer = TestComputer.build(test.getLevel(), test.absolutePos(POS), Direction.NORTH, tactcraft.mod.computer.CaseType.TOWER);
        for (int place : new int[] {-1, CaseBack.KEYBOARD, CaseBack.KEYBOARD_PS2, CaseBack.MOUSE}) {
            test.assertTrue(computer.card(place) == CaseBack.Card.NONE && (place < 0 || !computer.serial().hasSeveral(place) && !computer.serial().isSmall(place)),
                    "a card at " + place);
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void cablesGoIntoThePortThatIsPointedAt(GameTestHelper test) {
        PcCaseBlockEntity computer = build(test);
        BlockPos pos = test.absolutePos(POS), box = pos.west();
        ServerPlayer player = enter(test);
        TestComputer.put(computer, 10, Registry.CARD_SERIAL);
        TestComputer.put(computer, 11, Registry.CARD_SERIAL);
        test.getLevel().setBlockAndUpdate(box, Registry.RADIO_MODEM.get().defaultBlockState());
        SerialPorts ports = computer.serial();
        test.assertTrue(ports.number(3) == 1 && ports.number(4) == 2 && ports.number(0) == 0, "numbers");
        player.setItemInHand(InteractionHand.MAIN_HAND, Registry.SERIAL_CABLE.toStack());
        click(player, box, Direction.UP, 0.2);
        clickPort(player, pos, 0);
        test.assertFalse(player.getMainHandItem().isEmpty(), "that is the port of the monitor");
        clickPort(player, pos, 4);
        test.assertTrue(player.getMainHandItem().isEmpty() && ports.cable(4) != null && ports.cable(3) == null, "wrong port");
        test.runAfterDelay(8, () -> {
            test.assertTrue(pos.equals(monitor(test).hostPos()), "the old monitor has its cable");
            player.setItemInHand(InteractionHand.MAIN_HAND, Registry.SCREWDRIVER.toStack());
            clickPort(player, pos, 0);
            test.assertTrue(monitor(test).hostPos() == null, "the video cable should come off here too");
            player.setItemInHand(InteractionHand.MAIN_HAND, Registry.VIDEO_CABLE.toStack());
            click(player, pos.above(), Direction.WEST, 0.1);
            clickPort(player, pos, 3);
            test.assertTrue(monitor(test).hostPos() == null, "that is a COM port");
            clickPort(player, pos, 0);
            test.assertTrue(pos.equals(monitor(test).hostPos()), "should fit");
            computer.parts().setStackInSlot(10, ItemStack.EMPTY);
            test.assertTrue(ports.number(4) == 1 && ports.cable(4) != null, "the other card is COM1 now and keeps its cable");
            computer.parts().setStackInSlot(11, ItemStack.EMPTY);
            computer.parts().setStackInSlot(7, ItemStack.EMPTY);
            leave(test, player);
        });
        test.runAfterDelay(40, () -> {
            test.assertTrue(ports.cable(4) == null && monitor(test).hostPos() == null, "no card, no cable");
            test.succeed();
        });
    }

    /** Everything together: modems, masts, antennas, and XFER copying a program over the air. */
    @GameTest(template = "empty", timeoutTicks = PATIENCE)
    public static void filesTravelByRadio(GameTestHelper test) {
        ServerPlayer player = enter(test);
        BlockPos[] at = {test.absolutePos(POS), test.absolutePos(POS).above(2)};
        PcCaseBlockEntity[] pc = new PcCaseBlockEntity[2];
        RadioModemBlockEntity[] modem = new RadioModemBlockEntity[2];
        for (int i = 0; i < 2; i++) {
            pc[i] = i == 0 ? build(test) : TestComputer.build(test.getLevel(), at[1], Direction.NORTH, false);
            TestComputer.put(pc[i], 10, Registry.CARD_SERIAL);
            BlockPos box = at[i].west(), antenna = at[i].west(2);
            test.getLevel().setBlockAndUpdate(box, Registry.RADIO_MODEM.get().defaultBlockState());
            test.getLevel().setBlockAndUpdate(antenna, Registry.ANTENNA_WHIP.get().defaultBlockState());
            modem[i] = (RadioModemBlockEntity) test.getLevel().getBlockEntity(box);
            if (TestPower.exists()) {
                TestPower.unplug(test.getLevel(), at[i], Direction.NORTH, 1);
                TestPower.plugIn(test.getLevel(), at[i], Direction.NORTH, 1, box);
            }
            player.setItemInHand(InteractionHand.MAIN_HAND, Registry.SERIAL_CABLE.toStack());
            click(player, box, Direction.UP, 0.2);
            click(player, at[i], Direction.SOUTH, 0.2);
            test.assertTrue(player.getMainHandItem().isEmpty() && modem[i].cable(0) != null, "no serial cable");
            player.setItemInHand(InteractionHand.MAIN_HAND, Registry.COAX_CABLE.toStack());
            click(player, antenna, Direction.UP, 0.2);
            click(player, box, Direction.UP, 0.2);
            test.assertTrue(player.getMainHandItem().isEmpty() && antenna.equals(modem[i].antennaPos()), "no antenna");
            pc[i].insertFloppy(player, i == 0 ? Registry.FLOPPY_FREEDOS.toStack() : writableSystemFloppy(test), -1);
        }
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(pc[0].mains().isPresent() && pc[1].mains().isPresent()
                        && modem[0].mains().isPresent() && modem[1].mains().isPresent(), "no power"))
                .thenExecute(() -> {
                    pc[0].togglePower(player);
                    pc[1].togglePower(player);
                })
                .thenWaitUntil(() -> {
                    see(test, pc[0], "Press any key");
                    see(test, pc[1], "Press any key");
                })
                .thenIdle(10)  // DOS begins to wait for the key only after this text
                .thenExecute(() -> {
                    type(pc[0], 0x1D, 0x2E, 0xAE, 0x9D);  // Ctrl+C
                    type(pc[1], 0x1D, 0x2E, 0xAE, 0x9D);
                })
                .thenWaitUntil(() -> {
                    see(test, pc[0], "Terminate batch");
                    see(test, pc[1], "Terminate batch");
                })
                .thenExecute(() -> {
                    type(pc[0], "y");
                    type(pc[1], "y");
                })
                .thenWaitUntil(() -> {
                    see(test, pc[0], "A:\\>");
                    see(test, pc[1], "A:\\>");
                })
                .thenExecute(() -> {
                    type(pc[0], "xfer send ");  // the keyboard buffer holds fifteen keys
                    type(pc[1], "xfer get\r");
                })
                .thenWaitUntil(() -> {
                    see(test, pc[0], "xfer send");
                    see(test, pc[1], "Ready to receive");
                })
                .thenExecute(() -> type(pc[0], "term.com\r"))
                .thenWaitUntil(() -> see(test, pc[1], "TERM.COM exists. Overwrite"))
                .thenExecute(() -> type(pc[1], "y"))
                .thenWaitUntil(() -> {
                    see(test, pc[0], "Done.");
                    see(test, pc[1], "Done.");
                })
                .thenExecute(() -> {
                    test.assertFalse(modem[0].settings().monitor(), "settings");
                    player.setItemInHand(InteractionHand.MAIN_HAND, Registry.SCREWDRIVER.toStack());
                    click(player, at[0].west(), Direction.UP, 0.2);
                    click(player, at[0].west(), Direction.UP, 0.2);
                    test.assertTrue(player.getInventory().contains(Registry.COAX_CABLE.toStack())
                            && player.getInventory().contains(Registry.SERIAL_CABLE.toStack()), "cables should be back");
                    test.assertTrue(pc[0].serial().cable(3) == null && modem[0].antennaPos() == null, "still connected");
                    leave(test, player);
                })
                .thenSucceed();
    }

    /** An ordinary floppy with a copy of the installer on it. */
    static ItemStack writableSystemFloppy(GameTestHelper test) {
        ItemStack floppy = Registry.FLOPPY_BLANK.toStack();
        UUID id = UUID.randomUUID();
        floppy.set(Registry.DISK_ID.get(), id);
        Path disks = test.getLevel().getServer().getWorldPath(LevelResource.ROOT).resolve("tactcraft/disks");
        try (InputStream image = TactCraft.class.getResourceAsStream("/tactcraft/freedos/fdsetup.img")) {
            Files.copy(image, disks.resolve(id + ".img"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return floppy;
    }

    /** Sections, the antenna and its cable all find the top by themselves. */
    @GameTest(template = "empty")
    public static void mastsGrowFromBelow(GameTestHelper test) {
        ServerPlayer player = enter(test);
        BlockPos foot = test.absolutePos(new BlockPos(3, 1, 3));
        test.getLevel().setBlockAndUpdate(foot, Registry.MAST_SECTION.get().defaultBlockState());
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Registry.MAST_SECTION.get(), 2));
        click(player, foot, Direction.WEST, 0.5);
        click(player, foot, Direction.WEST, 0.5);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Registry.ANTENNA_YAGI.get()));
        click(player, foot, Direction.WEST, 0.5);
        test.assertTrue(player.getMainHandItem().isEmpty()
                && test.getLevel().getBlockState(foot.above(3)).is(Registry.ANTENNA_YAGI.get()), "no antenna on top");
        test.assertTrue(test.getLevel().getBlockState(foot).toString().contains("base")
                && test.getLevel().getBlockState(foot.above()).toString().contains("section")
                && test.getLevel().getBlockState(foot.above(2)).toString().contains("top"), "wrong parts");
        test.getLevel().setBlockAndUpdate(foot.west(), Registry.RADIO_MODEM.get().defaultBlockState());
        player.setItemInHand(InteractionHand.MAIN_HAND, Registry.COAX_CABLE.toStack());
        click(player, foot, Direction.WEST, 0.5);
        click(player, foot.west(), Direction.UP, 0.2);
        test.assertTrue(foot.above(3).equals(
                ((RadioModemBlockEntity) test.getLevel().getBlockEntity(foot.west())).antennaPos()), "not connected");
        leave(test, player);
        test.succeed();
    }

    private static final String KEYS = "\0\0331234567890-=\b\tqwertyuiop[]\r\0asdfghjkl;'`\0\\zxcvbnm,./\0*\0 ";

    static void type(ComputerHost computer, String text) {
        for (char c : text.toCharArray()) {
            if (c == ':') {
                type(computer, 0x2A, 0x27, 0xA7, 0xAA);
            } else {
                type(computer, KEYS.indexOf(c), KEYS.indexOf(c) | 0x80);
            }
        }
    }

    static void type(ComputerHost computer, int... codes) {
        if (computer instanceof RackServer server) {
            server.select();  // its keyboard serves the one that is seen
        }
        for (int code : codes) {
            computer.key(code);
        }
    }

    /** As in 1983: the 63 W supply runs two floppy drives, but not a hard disk. */
    @GameTest(template = "empty")
    public static void refusesToOverloadThePowerSupply(GameTestHelper test) {
        PcCaseBlockEntity computer = build(test);
        CaseInventory parts = computer.parts();
        parts.setStackInSlot(15, Registry.PSU_XT_63W.toStack());
        test.assertTrue(HardwareCheck.check(parts, true).orElse(null) == HardwareCheck.Fault.OVERLOAD, "a hard disk on 63 W");
        parts.setStackInSlot(9, ItemStack.EMPTY);
        parts.setStackInSlot(14, ItemStack.EMPTY);
        parts.setStackInSlot(CaseInventory.FIRST_DRIVE + 1, Registry.FLOPPY_DRIVE_360K.toStack());
        test.assertTrue(HardwareCheck.check(parts, true).isEmpty(), "two floppy drives fit, " + parts.peakLoad() + " W");
        parts.setStackInSlot(14, Registry.HARD_DRIVE_20MB.toStack());
        refuses(test, computer);
    }

    @GameTest(template = "empty", timeoutTicks = PATIENCE)
    public static void powerCutLosesTheMemoryButNotTheParts(GameTestHelper test) {
        PcCaseBlockEntity computer = build(test);
        if (!TestPower.exists()) {
            test.succeed();
            return;
        }
        switchOn(test, computer)
                .thenWaitUntil(() -> see(test, computer, "No operating system"))
                .thenExecute(() -> {
                    double watts = computer.mains().watts();
                    test.assertTrue(watts > 60 && Math.abs(watts - computer.watts()) < 15, "takes " + watts + " W");
                    volts(test, 0);
                })
                .thenWaitUntil(() -> test.assertFalse(computer.isOn(), "still on without power"))
                .thenExecute(() -> {
                    test.assertTrue(computer.frame() == null, "still running");
                    test.assertFalse(computer.parts().getStackInSlot(14).isEmpty(), "the hard disk is gone");
                    computer.togglePower(test.makeMockPlayer(GameType.SURVIVAL));
                    test.assertFalse(computer.isOn(), "no power, no computer");
                    volts(test, 230);
                })
                .thenWaitUntil(() -> test.assertTrue(computer.mains().isPresent(), "no power"))
                .thenExecute(() -> {
                    test.assertFalse(computer.isOn(), "must not start by itself");
                    computer.togglePower(test.makeMockPlayer(GameType.SURVIVAL));
                })
                .thenWaitUntil(() -> see(test, computer, "640 KB OK"))
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = PATIENCE)
    public static void batteryKeepsItRunningUntilEmpty(GameTestHelper test) {
        PcCaseBlockEntity computer = build(test);
        if (!TestPower.exists()) {
            test.succeed();
            return;
        }
        computer.parts().setStackInSlot(CaseInventory.UPS, Registry.UPS.toStack());
        switchOn(test, computer)
                .thenWaitUntil(() -> see(test, computer, "No operating system"))
                .thenExecute(() -> volts(test, 0))
                .thenWaitUntil(() -> test.assertFalse(computer.mains().isPresent(), "the outlet is still live"))
                .thenExecuteAfter(100, () -> {
                    test.assertTrue(computer.isOn() && computer.frame() != null, "the battery should carry it");
                    test.assertTrue(monitor(test).isLit(), "and the monitor");
                    double used = Battery.CAPACITY - Battery.charge(computer.parts().getStackInSlot(CaseInventory.UPS));
                    // About 110 W for five seconds through an inverter that wastes a fifth.
                    test.assertTrue(used > 0.12 && used < 0.30, "used " + used + " Wh");
                    computer.parts().getStackInSlot(CaseInventory.UPS).set(Registry.UPS_CHARGE.get(), 0.05);
                })
                .thenWaitUntil(() -> test.assertFalse(computer.isOn(), "runs on an empty battery"))
                .thenExecute(() -> {
                    test.assertTrue(computer.batteryPercent() == 0, "should be empty");
                    volts(test, 230);
                })
                .thenWaitUntil(() -> test.assertTrue(computer.batteryPercent() > 0, "should charge"))
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = PATIENCE)
    public static void stopsWhenTooHotAndStartsWhenCool(GameTestHelper test) {
        PcCaseBlockEntity computer = build(test);
        Player player = test.makeMockPlayer(GameType.SURVIVAL);
        switchOn(test, computer)
                .thenExecuteAfter(30, () -> {
                    test.assertTrue(computer.isOn() && computer.heat().celsius() < 40, computer.heat().celsius() + " C");
                    if (TestPower.exists()) {
                        double shown = TestPower.temperature(test.getLevel(), computer.getBlockPos());
                        test.assertTrue(Math.abs(shown - computer.heat().celsius()) < 0.1, "instruments show " + shown + " C");
                    }
                    computer.heat().set(CaseHeat.LIMIT + 5);
                })
                .thenWaitUntil(() -> test.assertFalse(computer.isOn(), "should stop"))
                .thenExecute(() -> {
                    computer.togglePower(player);
                    test.assertFalse(computer.isOn(), "still too hot");
                    computer.heat().set(30);
                    computer.togglePower(player);
                    test.assertTrue(computer.isOn(), "cool enough");
                })
                .thenSucceed();
    }

    private static double settled(double watts, double ambient, boolean fan, int openSides) {
        CaseHeat heat = new CaseHeat();
        for (int second = 0; second < 7200; second++) {
            heat.step(1, watts, ambient, true, fan, openSides);
        }
        return heat.celsius();
    }

    @GameTest(template = "empty")
    public static void heatDependsOnPlaceAndFans(GameTestHelper test) {
        double plains = CaseHeat.ambient(0.8, false, 0), desert = CaseHeat.ambient(2, false, 0);
        test.assertTrue(settled(85, plains, false, 4) < 35, "fine in a room");
        test.assertTrue(settled(85, desert, false, 4) < CaseHeat.UNSTABLE, "just fine in a desert");
        test.assertTrue(settled(85, CaseHeat.ambient(2, false, 2), false, 4) > CaseHeat.UNSTABLE, "three in a desert");
        test.assertTrue(settled(85, CaseHeat.ambient(2, false, 2), true, 4) < CaseHeat.UNSTABLE, "unless they have fans");
        test.assertTrue(settled(85, plains, false, 0) > CaseHeat.LIMIT, "walled in");
        test.assertTrue(settled(85, CaseHeat.ambient(2, true, 0), true, 4) > CaseHeat.LIMIT, "the Nether");
        test.succeed();
    }

    /** Version 0.1 had no places for the fan and the UPS. */
    @GameTest(template = "empty")
    public static void readsInventoriesOfOldWorlds(GameTestHelper test) {
        CaseInventory parts = build(test).parts();
        var registries = test.getLevel().registryAccess();
        var tag = parts.serializeNBT(registries);
        tag.putInt("Size", 18);
        CaseInventory loaded = new CaseInventory(CaseType.XT);
        loaded.deserializeNBT(registries, tag);
        test.assertTrue(loaded.getSlots() == CaseInventory.SIZE, loaded.getSlots() + " slots");
        test.assertTrue(loaded.getStackInSlot(14).is(Registry.HARD_DRIVE_20MB.get()), "the hard disk moved");
        test.assertTrue(loaded.isItemValid(CaseInventory.UPS, Registry.UPS.toStack()), "a UPS should fit");
        test.assertFalse(loaded.isItemValid(CaseInventory.FAN, Registry.UPS.toStack()), "but not in the place of the fan");
        test.succeed();
    }

    /** The power fails while the chunk is unloaded: it must boot anew, not wake with its old memory. */
    @GameTest(template = "empty", timeoutTicks = PATIENCE)
    public static void powerCutDuringSleepLosesTheMemory(GameTestHelper test) {
        PcCaseBlockEntity computer = build(test);
        if (!TestPower.exists()) {
            test.succeed();
            return;
        }
        switchOn(test, computer)
                .thenWaitUntil(() -> see(test, computer, "Press F8"))
                .thenExecute(() -> {
                    computer.key(F8);
                    computer.key(F8 | 0x80);
                })
                .thenWaitUntil(() -> see(test, computer, "4. Hard disk D:"))
                .thenExecute(() -> {
                    computer.sleep();
                    volts(test, 0);
                })
                .thenWaitUntil(() -> test.assertFalse(computer.isOn(), "still waiting for power"))
                .thenExecute(() -> volts(test, 230))
                .thenWaitUntil(() -> test.assertTrue(computer.mains().isPresent(), "no power"))
                .thenExecute(() -> computer.togglePower(test.makeMockPlayer(GameType.SURVIVAL)))
                .thenWaitUntil(() -> see(test, computer, "No operating system"))
                .thenSucceed();
    }

    private static void volts(GameTestHelper test, double volts) {
        TestPower.setVolts(test.getLevel(), test.absolutePos(POS), Direction.NORTH, volts);
    }

    @GameTest(template = "empty")
    public static void partsFitOnlyTheirConnectors(GameTestHelper test) {
        CaseInventory parts = new CaseInventory(CaseType.XT);
        test.assertFalse(parts.isItemValid(1, Registry.CPU_8086.toStack()), "a CPU needs a motherboard");
        parts.setStackInSlot(0, Registry.MOTHERBOARD_XT.toStack());
        test.assertTrue(parts.isItemValid(1, Registry.CPU_8086.toStack()), "the CPU should fit its socket");
        test.assertFalse(parts.isItemValid(7, Registry.CPU_8086.toStack()), "a CPU is not a card");
        parts.setStackInSlot(1, Registry.CPU_8086.toStack());
        test.assertFalse(parts.canRemove(0), "the motherboard still carries a CPU");
        test.assertFalse(parts.isItemValid(CaseInventory.FIRST_FLOPPY, Registry.FLOPPY_BLANK.toStack()),
                "a floppy needs a drive");
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void breakingTheCaseDropsTheParts(GameTestHelper test) {
        build(test);
        test.destroyBlock(POS);
        test.assertItemEntityPresent(Registry.CPU_8086.get(), POS, 3);
        test.assertItemEntityPresent(Registry.HARD_DRIVE_20MB.get(), POS, 3);
        test.succeed();
    }
}
