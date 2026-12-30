package tactcraft.mod.test;

import static tactcraft.mod.test.ComputerTests.PATIENCE;
import static tactcraft.mod.test.ComputerTests.POS;
import static tactcraft.mod.test.ComputerTests.see;
import static tactcraft.mod.test.ComputerTests.switchOn;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import tactcraft.emulator.SerialEvent;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.CaseBack;
import tactcraft.mod.block.MonitorBlockEntity;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.block.PeripheralBlockEntity.Port;
import tactcraft.mod.computer.CaseInventory;
import tactcraft.mod.computer.CaseType;

/** The 286 and the 386, and what fits which computer. */
@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class EraTests {
    private static final int F8 = 0x42;

    private static PcCaseBlockEntity build(GameTestHelper test, CaseType type) {
        return TestComputer.build(test.getLevel(), test.absolutePos(POS), Direction.NORTH, type);
    }

    @GameTest(template = "empty", timeoutTicks = PATIENCE)
    public static void a286Boots(GameTestHelper test) {
        PcCaseBlockEntity computer = build(test, CaseType.AT);
        computer.insertFloppy(test.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL), Registry.FLOPPY_FREEDOS.toStack(), 0);
        switchOn(test, computer)
                .thenWaitUntil(() -> see(test, computer, "40 MB"))
                .thenExecute(() -> {
                    see(test, computer, "80286");
                    test.assertTrue(((MonitorBlockEntity) test.getLevel().getBlockEntity(test.absolutePos(POS.above()))).isLit(), "dark");
                })
                .thenWaitUntil(() -> see(test, computer, "Step 1 of 3"))
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = PATIENCE)
    public static void a386BootsAndHearsItsKeyboard(GameTestHelper test) {
        PcCaseBlockEntity computer = build(test, CaseType.TOWER);
        switchOn(test, computer)
                .thenWaitUntil(() -> see(test, computer, "Press F8"))
                .thenExecute(() -> {
                    test.assertTrue(((MonitorBlockEntity) test.getLevel().getBlockEntity(test.absolutePos(POS.above()))).isLit(), "dark");
                    computer.key(F8);
                    computer.key(F8 | 0x80);
                })
                .thenWaitUntil(() -> see(test, computer, "4. Hard disk D:"))
                .thenSucceed();
    }

    private static void fits(GameTestHelper test, CaseInventory parts, int slot, ItemStack stack, boolean fits) {
        test.assertTrue(parts.isItemValid(slot, stack) == fits, stack + (fits ? " should fit a " : " should not fit a ") + parts.type());
    }

    @GameTest(template = "empty")
    public static void partsBelongToTheirTime(GameTestHelper test) {
        CaseInventory xt = new CaseInventory(CaseType.XT), at = new CaseInventory(CaseType.AT), tower = new CaseInventory(CaseType.TOWER);
        fits(test, xt, 0, Registry.MOTHERBOARD_286.toStack(), false);
        fits(test, at, 0, Registry.MOTHERBOARD_XT.toStack(), false);
        fits(test, tower, 0, Registry.MOTHERBOARD_286.toStack(), false);
        xt.setStackInSlot(0, Registry.MOTHERBOARD_XT.toStack());
        at.setStackInSlot(0, Registry.MOTHERBOARD_286.toStack());
        tower.setStackInSlot(0, Registry.MOTHERBOARD_386.toStack());
        fits(test, at, 1, Registry.CPU_8086.toStack(), false);
        fits(test, tower, 1, Registry.CPU_286.toStack(), false);
        fits(test, at, 3, Registry.RAM_SIMM_1MB.toStack(), false);
        // A short card in a long slot, but no long card in a short one.
        fits(test, xt, 7, Registry.CARD_VGA.toStack(), false);
        fits(test, at, 7, Registry.CARD_CGA.toStack(), true);
        fits(test, at, 7, Registry.CARD_VGA.toStack(), true);
        fits(test, at, 21, Registry.CARD_VGA.toStack(), false);
        fits(test, at, 21, Registry.CARD_SERIAL.toStack(), true);
        fits(test, at, CaseInventory.HARD_DISK, Registry.HARD_DRIVE_100MB.toStack(), false);
        fits(test, tower, CaseInventory.HARD_DISK, Registry.HARD_DRIVE_20MB.toStack(), false);
        fits(test, xt, CaseInventory.FIRST_DRIVE, Registry.FLOPPY_DRIVE_1200K.toStack(), false);
        fits(test, at, CaseInventory.FIRST_DRIVE, Registry.FLOPPY_DRIVE_1440K.toStack(), false);
        at.setStackInSlot(CaseInventory.FIRST_DRIVE, Registry.FLOPPY_DRIVE_1200K.toStack());
        tower.setStackInSlot(CaseInventory.FIRST_DRIVE, Registry.FLOPPY_DRIVE_1440K.toStack());
        fits(test, at, CaseInventory.FIRST_FLOPPY, Registry.FLOPPY_FREEDOS.toStack(), true);
        fits(test, at, CaseInventory.FIRST_FLOPPY, Registry.FLOPPY_BLANK_1200K.toStack(), true);
        fits(test, at, CaseInventory.FIRST_FLOPPY, Registry.FLOPPY_BLANK_720K.toStack(), false);
        fits(test, tower, CaseInventory.FIRST_FLOPPY, Registry.FLOPPY_BLANK_720K.toStack(), true);
        fits(test, tower, CaseInventory.FIRST_FLOPPY, Registry.FLOPPY_BLANK.toStack(), false);
        test.succeed();
    }

    /** Two SCSI disks, which nothing else takes, and floppies on the same card. */
    @GameTest(template = "empty", timeoutTicks = PATIENCE)
    public static void aServerHasTwoDisks(GameTestHelper test) {
        CaseInventory tower = new CaseInventory(CaseType.TOWER);
        fits(test, tower, CaseInventory.HARD_DISK, Registry.HARD_DRIVE_300MB.toStack(), false);
        fits(test, tower, CaseInventory.HARD_DISK_2, Registry.HARD_DRIVE_100MB.toStack(), false);
        fits(test, tower, CaseInventory.SUPPLY, Registry.PSU_SERVER.toStack(), false);
        PcCaseBlockEntity computer = build(test, CaseType.SERVER);
        fits(test, computer.parts(), CaseInventory.HARD_DISK_2, Registry.HARD_DRIVE_100MB.toStack(), false);
        TestComputer.put(computer, CaseInventory.HARD_DISK_2, Registry.HARD_DRIVE_300MB);
        computer.insertFloppy(test.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL), Registry.FLOPPY_FREEDOS.toStack(), 0);
        switchOn(test, computer)
                .thenWaitUntil(() -> {
                    see(test, computer, "300 MB");
                    test.assertTrue(TestComputer.text(computer).split("300 MB", -1).length == 3, "one disk");
                })
                .thenSucceed();
    }

    /** Keyboards of another time, monitors with another plug, and mice. */
    @GameTest(template = "empty", timeoutTicks = PATIENCE)
    public static void plugsFitOnlyTheirSockets(GameTestHelper test) {
        PcCaseBlockEntity computer = build(test, CaseType.TOWER);
        var level = test.getLevel();
        BlockPos pos = test.absolutePos(POS), keys = pos.north(), side = pos.west();
        ServerPlayer player = ComputerTests.enter(test);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(keys.equals(computer.device(Port.KEYBOARD)), "no keyboard"))
                .thenExecute(() -> {
                    test.destroyBlock(POS.north());
                    level.setBlockAndUpdate(keys, Registry.KEYBOARD_XT.get().defaultBlockState());
                    click(player, keys, pos);
                    test.assertTrue(computer.device(Port.KEYBOARD) == null, "an XT keyboard on a 386");
                    level.setBlockAndUpdate(keys, Registry.KEYBOARD_AT.get().defaultBlockState());
                    click(player, keys, pos);
                    test.assertTrue(keys.equals(computer.device(Port.KEYBOARD)), "an AT keyboard should do");

                    player.setItemInHand(InteractionHand.MAIN_HAND, Registry.VIDEO_CABLE.toStack());
                    ComputerTests.clickPort(player, pos, 0);
                    ComputerTests.click(player, pos.above(), Direction.WEST, 0.5);
                    test.assertFalse(player.getMainHandItem().isEmpty(), "nine pins into fifteen");
                    player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

                    level.setBlockAndUpdate(side, Registry.MOUSE_PS2.get().defaultBlockState());
                    click(player, side, pos);
                    test.assertTrue(side.equals(computer.device(Port.MOUSE)) && computer.hasMouse(), "no mouse");
                    test.destroyBlock(POS.west());
                    test.assertFalse(computer.hasMouse(), "the mouse is gone");
                    ComputerTests.leave(test, player);
                })
                .thenSucceed();
    }

    /** Takes the plug of a keyboard or mouse and puts it into the computer. */
    private static void click(ServerPlayer player, BlockPos device, BlockPos computer) {
        player.setShiftKeyDown(true);
        ComputerTests.click(player, device, Direction.UP, 0.1);
        player.setShiftKeyDown(false);
        ComputerTests.click(player, computer, Direction.WEST, 0.2);
    }

    /** An AT has small COM ports and an XT large ones; an adapter helps both ways. */
    @GameTest(template = "empty", timeoutTicks = PATIENCE)
    public static void adapterJoinsSmallAndLargePlugs(GameTestHelper test) {
        PcCaseBlockEntity at = build(test, CaseType.AT);
        BlockPos pos = test.absolutePos(POS), box = pos.west(), mouse = pos.east();
        TestComputer.put(at, 10, Registry.CARD_SERIAL);
        ServerPlayer player = ComputerTests.enter(test);
        test.getLevel().setBlockAndUpdate(box, Registry.RADIO_MODEM.get().defaultBlockState());
        player.setItemInHand(InteractionHand.MAIN_HAND, Registry.SERIAL_CABLE.toStack());
        ComputerTests.click(player, box, Direction.UP, 0.2);
        ComputerTests.clickPort(player, pos, 2);
        test.assertTrue(at.serial().cable(2) == null, "25 pins into nine");
        player.getInventory().setItem(5, Registry.ADAPTER.toStack());
        ComputerTests.clickPort(player, pos, 2);
        test.assertTrue(at.serial().cable(2) != null && at.serial().hasAdapter(2), "the adapter should help");
        test.assertTrue(player.getInventory().getItem(5).isEmpty(), "the adapter is used");

        player.getInventory().clearContent();
        test.getLevel().setBlockAndUpdate(mouse, Registry.MOUSE_SERIAL.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH));
        click(player, mouse, pos);
        test.assertFalse(at.hasMouse(), "nine pins into 25");
        player.getInventory().setItem(5, Registry.ADAPTER.toStack());
        ComputerTests.clickPort(player, pos, 3);
        test.assertTrue(at.hasMouse() && at.serial().hasAdapter(3), "the mouse should be connected");

        player.setItemInHand(InteractionHand.MAIN_HAND, Registry.SCREWDRIVER.toStack());
        ComputerTests.clickPort(player, pos, 2);
        ComputerTests.clickPort(player, pos, 2);
        test.assertTrue(player.getInventory().contains(Registry.SERIAL_CABLE.toStack())
                && player.getInventory().contains(Registry.ADAPTER.toStack()) && !at.serial().hasAdapter(2), "both should come back");
        test.destroyBlock(POS);
        test.assertItemEntityPresent(Registry.ADAPTER.get(), POS, 3);
        ComputerTests.leave(test, player);
        test.succeed();
    }

    /** The driver switches on the handshake lines and hears "M", then three characters per move. */
    @GameTest(template = "empty")
    public static void serialMouseSpeaks(GameTestHelper test) {
        BlockPos pos = test.absolutePos(POS);
        test.getLevel().setBlockAndUpdate(pos, Registry.MOUSE_SERIAL.get().defaultBlockState());
        var mouse = (tactcraft.mod.block.SerialMouseBlockEntity) test.getLevel().getBlockEntity(pos);
        List<Integer> greeting = mouse.speak(SerialEvent.CTS | SerialEvent.DSR);
        test.assertTrue(greeting.equals(List.of((int) 'M')), "it said " + greeting);
        mouse.move(-3, 70, 1);
        List<Integer> move = mouse.speak(SerialEvent.CTS | SerialEvent.DSR);
        test.assertTrue(move.equals(List.of(0x40 | 0x20 | 0x04 | 0x03, 0x3D, 0x06)), "it said " + move);
        test.assertTrue(mouse.speak(SerialEvent.CTS | SerialEvent.DSR).isEmpty(), "it should be quiet when it lies still");
        test.assertTrue(mouse.speak(0).isEmpty(), "no current");
        test.succeed();
    }

    /** The real mouse, cable, port, driver and shell together. */
    @GameTest(template = "empty", timeoutTicks = 2400)
    public static void mouseWorksInVikna(GameTestHelper test) {
        PcCaseBlockEntity computer = build(test, CaseType.AT);
        computer.parts().setStackInSlot(CaseInventory.HARD_DISK, ItemStack.EMPTY);
        computer.parts().setStackInSlot(CaseInventory.FIRST_DRIVE + 1, ItemStack.EMPTY);
        TestComputer.put(computer, CaseInventory.FIRST_DRIVE + 1, Registry.FLOPPY_DRIVE_1200K);
        BlockPos pos = test.absolutePos(POS), place = pos.north().west();
        ServerPlayer player = ComputerTests.enter(test);
        test.getLevel().setBlockAndUpdate(place, Registry.MOUSE_SERIAL.get().defaultBlockState());
        click(player, place, pos);
        test.assertTrue(computer.hasMouse(), "no mouse");
        var mouse = (tactcraft.mod.block.SerialMouseBlockEntity) test.getLevel().getBlockEntity(place);
        computer.insertFloppy(player, Registry.FLOPPY_FREEDOS.toStack(), 0);
        computer.insertFloppy(player, Registry.FLOPPY_VIKNA2.toStack(), 1);
        int[] before = new int[1];
        switchOn(test, computer)
                .thenWaitUntil(() -> see(test, computer, "Press any key"))
                .thenExecute(() -> ComputerTests.type(computer, 0x01, 0x81))
                .thenWaitUntil(() -> see(test, computer, "A:\\>"))
                .thenExecute(() -> PhoneTests.startSecondDrive(computer, "mouse"))
                .thenWaitUntil(() -> see(test, computer, "found one at a COM port"))
                .thenExecute(() -> PhoneTests.startSecondDrive(computer, "vikna"))
                .thenWaitUntil(() -> test.assertTrue(computer.frame() != null && computer.frame().isGraphics(), "no picture: " + TestComputer.text(computer).replaceAll(" +", " ")))
                .thenIdle(60)
                .thenExecute(() -> {
                    before[0] = java.util.Arrays.hashCode(computer.frame().data());
                    mouse.move(60, 40, 0);
                })
                .thenWaitUntil(() -> test.assertTrue(before[0] != java.util.Arrays.hashCode(computer.frame().data()), "the arrow did not move"))
                .thenExecute(() -> ComputerTests.leave(test, player))
                .thenSucceed();
    }
}
