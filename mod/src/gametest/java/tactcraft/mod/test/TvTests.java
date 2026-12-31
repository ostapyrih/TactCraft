package tactcraft.mod.test;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.tv.TvBlock;
import tactcraft.mod.tv.TvBlockEntity;
import tactcraft.mod.tv.TvInput;
import tactcraft.mod.tv.TvKey;
import tactcraft.mod.tv.TvRemoteItem;

@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class TvTests {
    private static final BlockPos TV = new BlockPos(1, 1, 1);

    private static TvBlockEntity place(GameTestHelper test, BlockPos pos, TvBlock block) {
        test.setBlock(pos, block);
        return (TvBlockEntity) test.getLevel().getBlockEntity(test.absolutePos(pos));
    }

    /** Presses a button of the front, as a player does. */
    private static void press(ServerPlayer player, TvBlockEntity tv, TvKey key) {
        int i = 0;
        while (tv.model().key(i) != key) {
            i++;
        }
        AABB box = tv.model().buttons().get(i);
        ComputerTests.click(player, tv.getBlockPos(), Direction.NORTH, box.getCenter().x, box.getCenter().y);
    }

    @GameTest(template = "empty")
    public static void televisionTakesThePictureOfACga(GameTestHelper test) {
        PcCaseBlockEntity computer = TestComputer.build(test.getLevel(), test.absolutePos(ComputerTests.POS), Direction.NORTH, true);
        TvBlockEntity tv = place(test, TV, Registry.TV_COLOR.get());
        TvBlockEntity old = place(test, TV.above(2), Registry.TV_WOODEN.get());
        BlockPos pc = computer.getBlockPos(), pos = tv.getBlockPos();
        ServerPlayer player = ComputerTests.enter(test);
        test.runAfterDelay(8, () -> {
            player.setItemInHand(InteractionHand.MAIN_HAND, Registry.AV_CABLE.toStack());
            ComputerTests.click(player, old.getBlockPos(), Direction.WEST, 0.3);
            ComputerTests.clickPort(player, pc, 1);
            test.assertTrue(old.source(TvInput.RCA) == null && computer.television() == null, "the old set has no such socket, and that is no video card");
            ComputerTests.click(player, pos, Direction.WEST, 0.3);
            ComputerTests.clickPort(player, pc, 0);
            test.assertTrue(pc.equals(tv.source(TvInput.RCA)) && pos.equals(computer.television()), "should be connected");
            test.assertTrue(player.getMainHandItem().isEmpty(), "the cable is used up");
            test.assertTrue(computer.device(tactcraft.mod.block.PeripheralBlockEntity.Port.VIDEO) != null, "a CGA serves its monitor, too");
            player.setItemInHand(InteractionHand.MAIN_HAND, Registry.SCREWDRIVER.toStack());
            ComputerTests.clickPort(player, pc, 0);
            test.assertTrue(computer.television() != null, "the monitor comes off first");
            ComputerTests.clickPort(player, pc, 0);
            test.assertTrue(computer.television() == null && player.getInventory().contains(Registry.AV_CABLE.toStack()), "then the television");
            player.setItemInHand(InteractionHand.MAIN_HAND, Registry.AV_CABLE.toStack());
            ComputerTests.clickPort(player, pc, 0);
            ComputerTests.click(player, pos, Direction.WEST, 0.3);
            test.assertTrue(pos.equals(computer.television()), "also in the other order");
            ComputerTests.leave(test, player);
            computer.parts().setStackInSlot(7, Registry.CARD_MDA.toStack());
        });
        test.runAfterDelay(20, () -> {
            test.assertTrue(tv.source(TvInput.RCA) == null, "no CGA, no cable");
            test.assertItemEntityPresent(Registry.AV_CABLE.get(), TV, 3);
            test.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void televisionHasButtonsAndPower(GameTestHelper test) {
        TvBlockEntity tv = place(test, TV, Registry.TV_COLOR.get()), old = place(test, TV.east(2), Registry.TV_WOODEN.get());
        TestPower.connect(test.getLevel(), tv.getBlockPos(), Direction.NORTH, tv.getBlockPos());
        if (TestPower.exists()) {
            TestPower.plugIn(test.getLevel(), tv.getBlockPos(), Direction.NORTH, 1, old.getBlockPos());
        }
        ServerPlayer player = ComputerTests.enter(test);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(tv.mains().isPresent() && old.mains().isPresent(), "no power"))
                .thenExecute(() -> {
                    test.assertFalse(tv.isLit() || old.isLit(), "nobody has switched them on");
                    press(player, tv, TvKey.CHANNEL_UP);
                    test.assertTrue(tv.channel() == 1, "its buttons are dead in standby");
                    press(player, tv, TvKey.POWER);
                    press(player, old, TvKey.POWER);
                    test.assertTrue(tv.isLit() && old.isLit(), "should be on");
                    press(player, tv, TvKey.CHANNEL_DOWN);
                    test.assertTrue(tv.channel() == 9, "round to the last channel");
                    press(player, tv, TvKey.INPUT);
                    test.assertTrue(tv.input() == TvInput.RCA, "the next input");
                    press(player, tv, TvKey.CHANNEL_UP);
                    test.assertTrue(tv.input() == TvInput.ANTENNA && tv.channel() == 9, "back to the aerial, where it was");
                    press(player, old, TvKey.CHANNEL_6);
                    press(player, old, TvKey.VOLUME_KNOB);
                    test.assertTrue(old.channel() == 6 && old.volume() == 6, "the old set");
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    if (TestPower.exists()) {
                        test.assertTrue(Math.abs(tv.mains().watts() - 70) < 5 && Math.abs(old.mains().watts() - 150) < 10,
                                tv.mains().watts() + " W, " + old.mains().watts() + " W");
                        TestPower.unplug(test.getLevel(), tv.getBlockPos(), Direction.NORTH, 1);
                    }
                })
                .thenWaitUntil(() -> test.assertTrue(old.isLit() != TestPower.exists(), "runs without a plug"))
                .thenExecute(() -> ComputerTests.leave(test, player))
                .thenSucceed();
    }

    @GameTest(template = "empty")
    public static void remoteControlNeedsToSeeTheTelevision(GameTestHelper test) {
        TvBlockEntity tv = place(test, TV.south(2), Registry.TV_COLOR.get()), old = place(test, TV.south(2).east(), Registry.TV_WOODEN.get());
        ServerPlayer player = ComputerTests.enter(test);
        Vec3 eye = Vec3.atBottomCenterOf(tv.getBlockPos().north(3));
        player.moveTo(eye.x, eye.y, eye.z, 0, 20);
        ItemStack remote = Registry.TV_REMOTE.toStack();
        TvRemoteItem item = (TvRemoteItem) remote.getItem();
        test.startSequence()
                .thenExecute(() -> {
                    if (item.hasCells()) {
                        item.press(player, remote, TvKey.CHANNEL_3);
                        test.assertFalse(item.hasPower(remote), "no cells yet");
                        TestPower.cells(remote, "alkaline_aaa", 1);
                        test.assertTrue(item.hasPower(remote), "with cells");
                    }
                    TestPower.connect(test.getLevel(), tv.getBlockPos(), Direction.NORTH, tv.getBlockPos());
                })
                .thenWaitUntil(() -> test.assertTrue(tv.mains().isPresent(), "no power"))
                .thenExecute(() -> {
                    item.press(player, remote, TvKey.POWER);
                    item.press(player, remote, TvKey.CHANNEL_3);
                    item.press(player, remote, TvKey.VOLUME_UP);
                    test.assertTrue(tv.isLit() && tv.channel() == 3 && tv.volume() == 6, "should obey");
                    test.assertTrue(old.channel() == 1, "it has no receiver");
                    test.setBlock(TV.south(), Blocks.GLASS);
                    item.press(player, remote, TvKey.CHANNEL_4);
                    test.assertTrue(tv.channel() == 4, "light goes through glass");
                    test.setBlock(TV.south(), Blocks.STONE);
                    item.press(player, remote, TvKey.CHANNEL_5);
                    test.assertTrue(tv.channel() == 4, "but not through stone");
                    test.setBlock(TV.south(), Blocks.AIR);
                    player.setYRot(180);
                    item.press(player, remote, TvKey.CHANNEL_5);
                    test.assertTrue(tv.channel() == 4, "one has to point at it");
                    ComputerTests.leave(test, player);
                })
                .thenSucceed();
    }
}
