package tactcraft.mod.test;

import static tactcraft.mod.test.ComputerTests.click;
import static tactcraft.mod.test.ComputerTests.enter;
import static tactcraft.mod.test.ComputerTests.leave;
import static tactcraft.mod.test.ComputerTests.see;
import static tactcraft.mod.test.ComputerTests.type;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.printer.PrinterBlockEntity;
import tactcraft.mod.printer.PrintoutItem;

@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class PrinterTests {
    /** DOS prints, a player tears the sheet off, then the cable and the card go. */
    @GameTest(template = "empty", timeoutTicks = 12_000)
    public static void dosPrintsOnPaper(GameTestHelper test) {
        BlockPos at = test.absolutePos(ComputerTests.POS), above = at.above(2);
        ServerPlayer player = enter(test);
        PcCaseBlockEntity pc = ComputerTests.build(test);
        pc.parts().setStackInSlot(9, ItemStack.EMPTY);  // without a hard disk there is nothing to install on
        pc.parts().setStackInSlot(14, ItemStack.EMPTY);
        pc.insertFloppy(player, Registry.FLOPPY_FREEDOS.toStack(), 0);
        test.getLevel().setBlockAndUpdate(above, Registry.PRINTER.get().defaultBlockState());
        PrinterBlockEntity printer = (PrinterBlockEntity) test.getLevel().getBlockEntity(above);
        TestPower.connect(test.getLevel(), above, Direction.NORTH, above);
        player.setItemInHand(InteractionHand.MAIN_HAND, Registry.PARALLEL_CABLE.toStack());
        click(player, at, Direction.SOUTH, 0.2);
        click(player, above, Direction.SOUTH, 0.2);
        test.assertTrue(printer.parallelEnd().computerPos() == null, "there is no card, so there is no port");
        TestComputer.put(pc, 11, Registry.CARD_PARALLEL);
        click(player, at, Direction.SOUTH, 0.2);
        click(player, above, Direction.SOUTH, 0.2);
        test.assertTrue(at.equals(printer.parallelEnd().computerPos()) && player.getMainHandItem().isEmpty(), "no cable");
        player.setItemInHand(InteractionHand.MAIN_HAND, Registry.PRINTER_PAPER.toStack());
        click(player, above, Direction.UP, 0.2);
        test.assertTrue(printer.sheets() == 32 && player.getMainHandItem().isEmpty(), "no paper");

        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(pc.mains().isPresent() && printer.mains().isPresent(), "no power"))
                .thenExecute(() -> pc.togglePower(player))
                .thenWaitUntil(() -> see(test, pc, "Press any key"))
                .thenExecute(() -> type(pc, 0x01, 0x81))
                .thenWaitUntil(() -> see(test, pc, "A:\\>"))
                .thenExecute(() -> type(pc, "echo hello "))  // the keyboard buffer holds fifteen keys
                .thenIdle(20)
                .thenExecute(() -> type(pc, "from dos"))
                .thenIdle(20)
                .thenExecute(() -> {
                    type(pc, 0x2A, 0x34, 0xB4, 0xAA);  // redirect
                    type(pc, "lpt1\r");
                })
                .thenIdle(200)
                .thenExecute(() -> {
                    click(player, above, Direction.UP, 0.2);
                    ItemStack paper = player.getMainHandItem();
                    test.assertTrue(paper.is(Registry.PRINTOUT.get()), "nothing printed: " + paper);
                    test.assertValueEqual(PrintoutItem.pages(paper), List.of("hello from dos"), "the sheet");
                    test.assertTrue(printer.sheets() == 31, "a sheet is used");
                    pc.parts().setStackInSlot(11, ItemStack.EMPTY);
                })
                .thenWaitUntil(() -> test.assertTrue(printer.parallelEnd().computerPos() == null, "the port is gone"))
                .thenExecute(() -> {
                    test.getLevel().setBlockAndUpdate(above, Blocks.AIR.defaultBlockState());
                    test.assertTrue(test.getLevel().getBlockState(above).isAir(), "it should stay broken");
                    leave(test, player);
                })
                .thenSucceed();
    }
}
