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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import tactcraft.emulator.IoPort;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.KvmBlock;
import tactcraft.mod.block.KvmBlockEntity;
import tactcraft.mod.block.MonitorBlockEntity;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.block.PeripheralBlockEntity;
import tactcraft.mod.block.SerialPeer;
import tactcraft.mod.block.TerminalBlockEntity;
import tactcraft.mod.computer.CaseInventory;
import tactcraft.mod.computer.CaseType;
import tactcraft.mod.computer.HardwareCheck;

/** What stands around a server: streamer, terminal and switch box. */
@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class ServerTests {
    private static void hold(ServerPlayer player, ItemStack stack) { player.setItemInHand(InteractionHand.MAIN_HAND, stack); }

    private static boolean sees(TerminalBlockEntity terminal, String text) { return screen(terminal).contains(text); }

    private static String screen(TerminalBlockEntity terminal) {
        byte[] data = terminal.terminal().frame().data();
        StringBuilder screen = new StringBuilder();
        for (int i = 0; i < data.length; i += 2) {
            screen.append((char) (data[i] & 0xFF));
        }
        return screen.toString();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void streamerTakesACassette(GameTestHelper test) {
        BlockPos pos = test.absolutePos(ComputerTests.POS);
        ServerPlayer player = enter(test);
        PcCaseBlockEntity server = TestComputer.build(test.getLevel(), pos, Direction.NORTH, CaseType.SERVER);
        hold(player, Registry.TAPE_CASSETTE.toStack());
        click(player, pos, Direction.NORTH, 8, 9.5);
        test.assertTrue(!server.hasCassette() && !player.getMainHandItem().isEmpty(), "there is no streamer yet");
        TestComputer.put(server, CaseInventory.TAPE_DRIVE, Registry.TAPE_DRIVE);
        test.assertTrue(HardwareCheck.ports(server.parts()).contains(IoPort.TAPE), "no port");
        click(player, pos, Direction.NORTH, 8, 9.5);
        test.assertTrue(server.hasCassette() && player.getMainHandItem().isEmpty() && !server.parts().canRemove(CaseInventory.TAPE_DRIVE), "not in");
        ComputerTests.switchOn(test, server)
                .thenWaitUntil(() -> see(test, server, "KB OK"))
                .thenExecute(() -> {
                    click(player, pos, Direction.NORTH, 8, 9.5);
                    test.assertTrue(!server.hasCassette() && player.getInventory().contains(s -> s.is(Registry.TAPE_CASSETTE.get())), "not out");
                    server.parts().setStackInSlot(CaseInventory.TAPE, player.getInventory().removeItem(player.getInventory().findSlotMatchingItem(
                            player.getInventory().items.stream().filter(s -> s.is(Registry.TAPE_CASSETTE.get())).findFirst().orElseThrow()), 1));
                    test.assertTrue(server.isOn(), "still on");
                    leave(test, player);
                })
                .thenSucceed();
    }

    /** DOS hands its prompt to a terminal. */
    @GameTest(template = "empty", timeoutTicks = 12_000)
    public static void terminalHasThePromptOfDos(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos pos = test.absolutePos(ComputerTests.POS), at = pos.above(2);
        ServerPlayer player = enter(test);
        PcCaseBlockEntity pc = ComputerTests.build(test);
        TestComputer.put(pc, 10, Registry.CARD_SERIAL);
        pc.parts().setStackInSlot(9, ItemStack.EMPTY);  // without a hard disk there is nothing to install on
        pc.parts().setStackInSlot(14, ItemStack.EMPTY);
        pc.insertFloppy(player, Registry.FLOPPY_FREEDOS.toStack(), 0);
        TestComputer.put(pc, CaseInventory.FIRST_DRIVE + 1, Registry.FLOPPY_DRIVE_360K);
        pc.insertFloppy(player, Registry.FLOPPY_COMM.toStack(), 1);
        level.setBlockAndUpdate(at, Registry.TERMINAL.get().defaultBlockState());
        TestPower.connect(level, at, Direction.NORTH, at);
        TerminalBlockEntity terminal = (TerminalBlockEntity) level.getBlockEntity(at);
        hold(player, Registry.SERIAL_CABLE.toStack());
        click(player, pos, Direction.SOUTH, 0.2);
        click(player, at, Direction.SOUTH, 0.2);
        test.assertTrue(new SerialPeer.End(at, 0).equals(pc.serial().cable(3)) && player.getMainHandItem().isEmpty(), "not connected");
        ComputerTests.switchOn(test, pc)
                .thenWaitUntil(() -> see(test, pc, "Press any key"))
                .thenExecute(() -> type(pc, 0x01, 0x81))
                .thenWaitUntil(() -> see(test, pc, "A:\\>"))
                .thenExecute(() -> type(pc, "b:remote\r"))
                .thenWaitUntil(() -> test.assertTrue(terminal.isOn() && sees(terminal, "A:\\>"), "no prompt"))
                .thenExecute(() -> {
                    test.assertTrue(terminal.terminal().frame().isValid(), "frame");
                    terminal.paste("echo from afar\n");
                })
                .thenWaitUntil(() -> test.assertTrue(sees(terminal, "from afar  "), "no answer: " + screen(terminal)))
                .thenExecute(() -> {
                    hold(player, Registry.SCREWDRIVER.toStack());
                    click(player, at, Direction.SOUTH, 0.2);
                    test.assertTrue(pc.serial().cable(3) == null && player.getInventory().contains(Registry.SERIAL_CABLE.toStack()), "still connected");
                    leave(test, player);
                })
                .thenSucceed();
    }

    /** Two computers with a single monitor and keyboard. */
    @GameTest(template = "empty", timeoutTicks = 12_000)
    public static void switchBoxServesTwoComputers(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos posA = test.absolutePos(ComputerTests.POS), posB = posA.above(2), at = posA.west(), screen = at.above(), keys = at.north();
        ServerPlayer player = enter(test);
        PcCaseBlockEntity a = TestComputer.build(level, posA, Direction.NORTH, CaseType.TOWER), b = TestComputer.build(level, posB, Direction.NORTH, CaseType.TOWER);
        for (BlockPos pos : new BlockPos[] {posA, posB}) {
            level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(pos.north(), Blocks.AIR.defaultBlockState());
        }
        level.setBlockAndUpdate(at, Registry.KVM.get().defaultBlockState());
        level.setBlockAndUpdate(screen, Registry.MONITOR_VGA.get().defaultBlockState());
        level.setBlockAndUpdate(keys, Registry.KEYBOARD_PS2.get().defaultBlockState());
        KvmBlockEntity box = (KvmBlockEntity) level.getBlockEntity(at);
        MonitorBlockEntity monitor = (MonitorBlockEntity) level.getBlockEntity(screen);
        PeripheralBlockEntity keyboard = (PeripheralBlockEntity) level.getBlockEntity(keys);
        for (BlockPos pos : new BlockPos[] {posA, posB}) {
            hold(player, Registry.KVM_CABLE.toStack());
            click(player, at, Direction.UP, 0.2);
            click(player, pos, Direction.SOUTH, 0.2);
            test.assertTrue(player.getMainHandItem().isEmpty() && box.indexOf(pos) >= 0, "no cable");
        }
        hold(player, Registry.VGA_CABLE.toStack());
        click(player, screen, Direction.SOUTH, 0.2);
        click(player, at, Direction.UP, 0.2);
        keyboard.connect(at);
        test.assertTrue(player.getMainHandItem().isEmpty() && at.equals(monitor.hostPos()) && at.equals(keyboard.hostPos()), "no monitor");
        test.assertTrue(monitor.computer() == a && a.kvm() == box, "the first is selected");
        a.parts().setStackInSlot(CaseInventory.HARD_DISK, ItemStack.EMPTY);  // then there is nothing to install on
        a.parts().setStackInSlot(CaseInventory.FIRST_DRIVE, ItemStack.EMPTY);
        TestComputer.put(a, CaseInventory.FIRST_DRIVE, Registry.FLOPPY_DRIVE_1440K);
        a.insertFloppy(player, Registry.FLOPPY_FREEDOS_720K.toStack(), 0);
        click(player, at, Direction.NORTH, 9.7, 2);
        test.assertTrue(level.getBlockState(at).getValue(KvmBlock.SELECTED) == 2 && monitor.computer() == b, "the second button");
        ComputerTests.switchOn(test, a)
                .thenWaitUntil(() -> see(test, a, "Press any key"))
                .thenExecute(() -> type(a, 0x01, 0x81))
                .thenIdle(100)
                .thenExecute(() -> {
                    see(test, a, "Press any key");
                    test.assertTrue(!TestComputer.text(a).contains("A:\\>") && !TestComputer.text(a).contains("B:\\>"), "it should not hear the key");
                    click(player, at, Direction.NORTH, 12.9, 2);
                    test.assertTrue(monitor.computer() == a, "the first button");
                    type(a, 0x01, 0x81);
                })
                .thenWaitUntil(() -> see(test, a, ":\\>"))
                .thenExecute(() -> {
                    hold(player, Registry.SCREWDRIVER.toStack());
                    click(player, at, Direction.UP, 0.2);
                    test.assertTrue(box.indexOf(posA) < 0 && a.kvm() == null && box.indexOf(posB) == 1
                            && player.getInventory().contains(Registry.KVM_CABLE.toStack()), "still connected");
                    level.setBlockAndUpdate(posB, Blocks.AIR.defaultBlockState());
                })
                .thenWaitUntil(() -> test.assertTrue(box.indexOf(posB) < 0, "the computer is gone"))
                .thenExecute(() -> {
                    level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
                    leave(test, player);
                })
                .thenWaitUntil(() -> test.assertTrue(monitor.hostPos() == null && keyboard.hostPos() == null, "the box is gone"))
                .thenSucceed();
    }
}
