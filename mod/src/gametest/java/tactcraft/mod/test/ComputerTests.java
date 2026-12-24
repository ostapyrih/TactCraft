package tactcraft.mod.test;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.PcCaseBlock;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.computer.CaseInventory;

@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class ComputerTests {
    private static final BlockPos POS = new BlockPos(2, 1, 2);
    private static final int F8 = 0x42;
    /** The test server ticks faster than real time while computers run on other threads, so be generous. */
    private static final int PATIENCE = 60_000;

    private static PcCaseBlockEntity build(GameTestHelper test) {
        return TestComputer.build(test.getLevel(), test.absolutePos(POS), Direction.NORTH, false);
    }

    private static void see(GameTestHelper test, PcCaseBlockEntity computer, String text) {
        test.assertTrue(TestComputer.text(computer).contains(text), "no \"" + text + "\" on the screen");
    }

    @GameTest(template = "empty", timeoutTicks = PATIENCE)
    public static void bootsAndAsksForASystem(GameTestHelper test) {
        PcCaseBlockEntity computer = build(test);
        computer.togglePower(test.makeMockPlayer(GameType.SURVIVAL));
        test.assertTrue(computer.isOn(), "should be on");
        test.assertBlockProperty(POS, PcCaseBlock.ON, true);
        test.succeedWhen(() -> {
            see(test, computer, "640 KB OK");
            see(test, computer, "Hard disk C:      20 MB");
            see(test, computer, "No operating system");
        });
    }

    @GameTest(template = "empty", timeoutTicks = PATIENCE)
    public static void installerFloppyBoots(GameTestHelper test) {
        PcCaseBlockEntity computer = build(test);
        Player player = test.makeMockPlayer(GameType.SURVIVAL);
        computer.insertFloppy(player, Registry.FLOPPY_FREEDOS.toStack());
        test.assertBlockProperty(POS, PcCaseBlock.DISK, true);
        computer.togglePower(player);
        test.succeedWhen(() -> see(test, computer, "Step 1 of 3"));
    }

    @GameTest(template = "empty", timeoutTicks = PATIENCE)
    public static void continuesAfterSleeping(GameTestHelper test) {
        PcCaseBlockEntity computer = build(test);
        computer.togglePower(test.makeMockPlayer(GameType.SURVIVAL));
        test.startSequence()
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
        computer.togglePower(test.makeMockPlayer(GameType.SURVIVAL));
        test.assertFalse(computer.isOn(), "should stay off");
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void partsFitOnlyTheirConnectors(GameTestHelper test) {
        CaseInventory parts = new CaseInventory();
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
