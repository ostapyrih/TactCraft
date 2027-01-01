package tactcraft.mod.test;

import static tactcraft.mod.test.ComputerTests.click;
import static tactcraft.mod.test.ComputerTests.see;
import static tactcraft.mod.test.ComputerTests.type;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.CaseBack;
import tactcraft.mod.block.CaseFront;
import tactcraft.mod.block.MonitorBlock;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.computer.CaseInventory;
import tactcraft.mod.computer.CaseType;
import tactcraft.mod.palmtop.PalmtopBlockEntity;
import tactcraft.mod.palmtop.PortableDriveBlock;
import tactcraft.mod.radio.AnalyzerBlock;

/** Memory cards, the portable floppy drive, and the buttons of devices. */
@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class DriveTests {
    private static final BlockPos FIRST = new BlockPos(1, 1, 1), SECOND = new BlockPos(3, 1, 1);

    private static PalmtopBlockEntity palmtop(GameTestHelper test, BlockPos at) {
        return MobileTests.place(test.getLevel(), test.absolutePos(at), Registry.PALMTOP, Direction.NORTH);
    }

    private static void empty(ServerPlayer player) { player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY); }

    /** A file goes from one palmtop to another on a card, while both are on. */
    @GameTest(template = "empty", timeoutTicks = 3000, batch = "memoryCard")
    public static void cardCarriesFiles(GameTestHelper test) {
        ServerPlayer player = ComputerTests.enter(test);
        PalmtopBlockEntity first = palmtop(test, FIRST), second = palmtop(test, SECOND);
        first.togglePower(player);
        second.togglePower(player);
        PhoneTests.hold(player, Registry.MEMORY_CARD_512K);
        click(player, first.getBlockPos(), Direction.UP, 0.1);
        test.assertTrue(first.hasCard() && player.getMainHandItem().isEmpty(), "not in the slot");
        test.startSequence()
                .thenWaitUntil(() -> {
                    see(test, first, "C:\\>");
                    see(test, second, "C:\\>");
                })
                .thenExecute(() -> type(first, "copy fd*.* a:\r"))
                .thenWaitUntil(() -> see(test, first, "FDCONFIG.SYS"))
                .thenIdle(60)
                .thenExecute(() -> {
                    empty(player);
                    // The front where it sticks out, and later the button on the screen.
                    click(player, first.getBlockPos(), Direction.NORTH, 0.5, 0.5);
                    test.assertTrue(first.hasCard(), "the front is not the card");
                    var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atLowerCornerOf(first.getBlockPos()).add(0.03, 0.1, 0.6),
                            Direction.UP, first.getBlockPos(), false);
                    player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
                    test.assertTrue(!first.hasCard() && player.getMainHandItem().is(Registry.MEMORY_CARD_512K.get()), "card in " + player.getMainHandItem());
                    // Faster than the computers can close it: the last one gets it all the same.
                    for (int i = 0; i < 10; i++) {
                        click(player, second.getBlockPos(), Direction.UP, 0.1);
                        second.ejectCard(player);
                        click(player, first.getBlockPos(), Direction.UP, 0.1);
                        first.ejectCard(player);
                    }
                    click(player, second.getBlockPos(), Direction.UP, 0.1);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    type(second, "dir a:fd*.*\r");
                })
                .thenWaitUntil(() -> see(test, second, "FDCONFIG SYS"))
                .thenWaitUntil(() -> see(test, second, "bytes free"))  // DIR needs the card until here
                .thenIdle(20)
                .thenExecute(() -> {
                    second.ejectCard(player);
                    test.assertTrue(!second.hasCard() && player.getMainHandItem().is(Registry.MEMORY_CARD_512K.get()), "the button does nothing");
                    click(player, second.getBlockPos(), Direction.UP, 0.1);
                    type(second, "battery\r");
                })
                .thenWaitUntil(() -> see(test, second, TestPower.exists() ? "Time left" : "battery full"))
                .thenExecute(() -> {
                    test.getLevel().destroyBlock(second.getBlockPos(), true);
                    ItemStack item = test.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                            new AABB(second.getBlockPos()).inflate(2)).getFirst().getItem();
                    test.assertTrue(item.has(net.minecraft.core.component.DataComponents.CONTAINER), "the card is lost");
                    ComputerTests.leave(test, player);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "memoryCardReader")
    public static void readerTakesOneCard(GameTestHelper test) {
        ServerPlayer player = ComputerTests.enter(test);
        BlockPos pos = test.absolutePos(new BlockPos(2, 1, 2));
        PcCaseBlockEntity computer = TestComputer.build(test.getLevel(), pos, Direction.NORTH, false);
        PhoneTests.hold(player, Registry.MEMORY_CARD_1MB);
        click(player, pos, Direction.SOUTH, 0.2);
        test.assertTrue(!computer.hasMemoryCard(), "a card without a reader");
        TestComputer.put(computer, 10, Registry.CARD_MEMORY_READER);
        int place = CaseInventory.cardPosition(10);
        test.assertTrue(computer.card(place) == CaseBack.Card.READER, "no bracket");
        var middle = CaseBack.box(CaseType.XT, place).getCenter();
        // The back is seen from the other side.
        click(player, pos, Direction.SOUTH, 16 - middle.x, middle.y);
        test.assertTrue(computer.hasMemoryCard() && player.getMainHandItem().isEmpty(), "not in the reader");
        test.assertFalse(computer.parts().canRemove(10), "the reader comes out with its card");
        test.assertTrue(computer.parts().getStackInSlot(CaseInventory.MEMORY_CARD).has(Registry.DISK_ID.get()), "no files");
        test.startSequence()
                .thenIdle(20)
                .thenExecute(() -> computer.togglePower(player))
                .thenWaitUntil(() -> test.assertTrue(computer.isOn(), "off"))
                .thenIdle(20)
                .thenExecute(() -> {
                    click(player, pos, Direction.SOUTH, 16 - middle.x, middle.y);
                    test.assertTrue(!computer.hasMemoryCard() && player.getMainHandItem().is(Registry.MEMORY_CARD_1MB.get()), "not in the hand");
                    test.assertTrue(computer.isOn(), "off now");
                    ComputerTests.leave(test, player);
                })
                .thenSucceed();
    }

    /** As if the player had put this drive down. */
    static void place(ServerPlayer player, BlockPos at, ItemStack stack) {
        MobileTests.place(player.serverLevel(), at, Registry.PORTABLE_DRIVE, Direction.NORTH);
        var state = player.level().getBlockState(at);
        state.getBlock().setPlacedBy(player.level(), at, state, player, stack);
    }

    /** All kinds of AA cells run the drive, until they are flat. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "portableCells")
    public static void cellsRunTheDrive(GameTestHelper test) {
        ItemStack stack = Registry.PORTABLE_DRIVE_ITEM.toStack();
        var item = Registry.PORTABLE_DRIVE_ITEM.get();
        if (!TestPower.exists()) {
            test.assertTrue(item.hasPower(stack) && !item.hasCells(), "it needs cells without VoltCraft");
            test.succeed();
            return;
        }
        test.assertFalse(item.hasPower(stack), "works without cells");
        for (String kind : new String[] {"alkaline", "zinc_carbon", "nicd", "nimh"}) {
            TestPower.cells(stack, kind, 1);
            test.assertTrue(item.hasPower(stack) && item.percent(stack) == 100, kind);
            int minutes = 0;
            for (; item.hasPower(stack) && minutes < 10_000; minutes++) {
                item.drain(stack, tactcraft.mod.palmtop.PortableDriveItem.BUSY_WATTS, 1200);
            }
            TactCraft.LOG.info("The portable drive turns {} minutes on {}", minutes, kind);
            test.assertTrue(minutes > 20 && minutes < 600, kind + " for " + minutes + " minutes");
        }
        test.succeed();
    }

    /** New palmtops know the drive already. */
    @GameTest(template = "empty", timeoutTicks = 3000, batch = "portableDrive")
    public static void portableDriveIsDriveD(GameTestHelper test) {
        ServerPlayer player = ComputerTests.enter(test);
        PalmtopBlockEntity palmtop = palmtop(test, FIRST);
        BlockPos drive = test.absolutePos(SECOND);
        place(player, drive, TestPower.cells(Registry.PORTABLE_DRIVE_ITEM.toStack(), "zinc_carbon", 1));
        PhoneTests.hold(player, Registry.SERIAL_CABLE);
        click(player, drive, Direction.UP, 0.1);
        click(player, palmtop.getBlockPos(), Direction.UP, 0.1);
        test.assertTrue(palmtop.serial().cable(0) != null, "no cable");
        PhoneTests.hold(player, Registry.FLOPPY_PBX);
        click(player, drive, Direction.UP, 0.1);
        test.assertBlockProperty(SECOND, PortableDriveBlock.DISK, false);
        PhoneTests.hold(player, Registry.FLOPPY_PBX_720K);
        click(player, drive, Direction.UP, 0.1);
        palmtop.togglePower(player);
        test.startSequence()
                .thenWaitUntil(() -> {
                    test.assertBlockProperty(SECOND, PortableDriveBlock.DISK, true);
                    see(test, palmtop, "C:\\>");
                })
                .thenExecute(() -> type(palmtop, "dir d:v*.com\r"))
                .thenWaitUntil(() -> see(test, palmtop, "VPBX"))
                .thenExecute(() -> {
                    empty(player);
                    click(player, drive, Direction.UP, 0.1);
                    test.assertTrue(player.getMainHandItem().is(Registry.FLOPPY_PBX_720K.get()), "still inside");
                    test.getLevel().destroyBlock(drive, true);
                    test.assertItemEntityPresent(Registry.PORTABLE_DRIVE_ITEM.get(), SECOND, 2);
                    ComputerTests.leave(test, player);
                })
                .thenSucceed();
    }

    /** The button of the monitor leaves the computer alone, and the reset button starts it anew. */
    @GameTest(template = "empty", timeoutTicks = 3000, batch = "buttons")
    public static void buttonsWork(GameTestHelper test) {
        ServerPlayer player = ComputerTests.enter(test);
        BlockPos at = new BlockPos(2, 1, 2), pos = test.absolutePos(at), analyzer = new BlockPos(0, 1, 0);
        PcCaseBlockEntity computer = TestComputer.build(test.getLevel(), pos, Direction.NORTH, true);
        MobileTests.place(test.getLevel(), test.absolutePos(analyzer), Registry.ANALYZER, Direction.NORTH);
        empty(player);
        click(player, test.absolutePos(analyzer), Direction.NORTH, 11.9, 3);
        test.assertBlockProperty(analyzer, AnalyzerBlock.ON, false);
        click(player, test.absolutePos(analyzer), Direction.NORTH, 11.9, 3);
        test.assertBlockProperty(analyzer, AnalyzerBlock.ON, true);
        test.startSequence()
                .thenIdle(20)
                .thenExecute(() -> computer.togglePower(player))
                .thenWaitUntil(() -> {
                    test.assertBlockProperty(at.above(), MonitorBlock.LIT, true);
                    see(test, computer, "No operating system");
                })
                .thenExecute(() -> {
                    click(player, pos.above(), Direction.NORTH, 12.7, 2.9 - MonitorBlock.DROP);
                    test.assertBlockProperty(at.above(), MonitorBlock.LIT, false);
                    test.assertTrue(computer.isOn(), "the computer went off, too");
                })
                .thenIdle(30)
                .thenExecute(() -> {
                    test.assertBlockProperty(at.above(), MonitorBlock.LIT, false);
                    click(player, pos.above(), Direction.NORTH, 12.7, 2.9 - MonitorBlock.DROP);
                    test.assertBlockProperty(at.above(), MonitorBlock.LIT, true);
                    click(player, pos, Direction.NORTH, 13.65, 1.8);
                })
                .thenWaitUntil(() -> test.assertFalse(TestComputer.text(computer).contains("No operating system"), "not started anew"))
                .thenExecute(() -> {
                    test.assertTrue(computer.isOn(), "off");
                    ComputerTests.leave(test, player);
                })
                .thenSucceed();
    }
}
