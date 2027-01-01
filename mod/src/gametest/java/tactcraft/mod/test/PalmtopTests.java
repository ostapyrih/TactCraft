package tactcraft.mod.test;

import static tactcraft.mod.test.ComputerTests.see;
import static tactcraft.mod.test.ComputerTests.type;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.palmtop.PalmtopBlock;
import tactcraft.mod.palmtop.PalmtopBlockEntity;
import tactcraft.mod.walkie.Rechargeable;

@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class PalmtopTests {
    private static final BlockPos FIRST = new BlockPos(1, 1, 1), SECOND = new BlockPos(3, 1, 1);

    private static BlockHitResult on(BlockPos pos) { return new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false); }

    /** Puts what is in the hand down, as a player does. */
    private static PalmtopBlockEntity putDown(GameTestHelper test, Player player, BlockPos at) {
        BlockPos pos = test.absolutePos(at);
        player.getMainHandItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, on(pos)));
        return (PalmtopBlockEntity) test.getLevel().getBlockEntity(pos);
    }

    private static void click(GameTestHelper test, Player player, PalmtopBlockEntity palmtop) {
        BlockPos pos = palmtop.getBlockPos();
        var state = test.getLevel().getBlockState(pos);
        if (state.useItemOn(player.getMainHandItem(), test.getLevel(), player, InteractionHand.MAIN_HAND, on(pos)).consumesAction()) {
            return;
        }
        state.useWithoutItem(test.getLevel(), player, on(pos));
    }

    /** What was on the screen is there again after a walk, and so are the files. */
    @GameTest(template = "empty", timeoutTicks = 3000, batch = "palmtop")
    public static void sleepsInThePocket(GameTestHelper test) {
        Player player = test.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, Registry.PALMTOP_ITEM.toStack());
        PalmtopBlockEntity first = putDown(test, player, FIRST);
        test.assertTrue(first != null && player.getMainHandItem().isEmpty(), "not on the table");
        PalmtopBlockEntity[] second = new PalmtopBlockEntity[1];
        double[] charge = new double[1];
        test.startSequence()
                .thenExecute(() -> {
                    click(test, player, first);
                    test.assertTrue(first.isOn(), "off");
                    test.assertBlockProperty(FIRST, PalmtopBlock.OPEN, true);
                })
                .thenWaitUntil(() -> see(test, first, "C:\\>"))
                .thenExecute(() -> type(first, "echo pocket"))
                .thenWaitUntil(() -> see(test, first, "echo pocket"))
                .thenExecute(() -> {
                    player.setShiftKeyDown(true);
                    click(test, player, first);
                    player.setShiftKeyDown(false);
                    ItemStack item = player.getMainHandItem();
                    test.assertTrue(item.is(Registry.PALMTOP_ITEM.get()) && item.has(Registry.DISK_ID.get()), "not in the hand: " + item);
                    test.assertBlockNotPresent(Registry.PALMTOP.get(), FIRST);
                    charge[0] = Rechargeable.charge(item);
                    second[0] = putDown(test, player, SECOND);
                    test.assertFalse(second[0].isOn(), "on by itself");
                    click(test, player, second[0]);
                })
                .thenWaitUntil(() -> see(test, second[0], "echo pocket"))
                .thenExecute(() -> {
                    test.assertTrue(charge[0] > 0, "no charge");
                    type(second[0], " text\r");
                })
                .thenWaitUntil(() -> see(test, second[0], "pocket text                "))
                .thenExecute(() -> {
                    test.getLevel().destroyBlock(second[0].getBlockPos(), true);
                    test.assertItemEntityPresent(Registry.PALMTOP_ITEM.get(), SECOND, 2);
                })
                .thenSucceed();
    }

    /** The card of the programmer brings windows, and the pen works in them. */
    @GameTest(template = "empty", timeoutTicks = 4000, batch = "pocketVikna")
    public static void installsPocketVikna(GameTestHelper test) {
        net.minecraft.server.level.ServerPlayer player = ComputerTests.enter(test);
        player.setItemInHand(InteractionHand.MAIN_HAND, Registry.PALMTOP_ITEM.toStack());
        PalmtopBlockEntity palmtop = putDown(test, player, FIRST);
        click(test, player, palmtop);
        player.setItemInHand(InteractionHand.MAIN_HAND, Registry.MEMORY_CARD_POCKET.toStack());
        ComputerTests.click(player, palmtop.getBlockPos(), net.minecraft.core.Direction.UP, 0.1);
        test.assertTrue(palmtop.hasCard(), "no card");
        test.startSequence()
                .thenWaitUntil(() -> see(test, palmtop, "C:\\>"))
                .thenExecute(() -> type(palmtop, "a:\rinstall\r"))
                .thenWaitUntil(() -> see(test, palmtop, "Type VIKNA to open it"))
                .thenIdle(40)
                .thenExecute(() -> type(palmtop, "c:\rcls\rvikna\r"))
                .thenWaitUntil(() -> test.assertTrue(TestComputer.isGraphics(palmtop), "no windows"))
                .thenIdle(200)
                .thenExecute(() -> {  // "DOS prompt" on the desktop
                    palmtop.pen(264, 36, true);
                    palmtop.pen(264, 36, false);
                })
                .thenWaitUntil(() -> see(test, palmtop, ">"))
                .thenSucceed();
    }

    /** There is no floppy drive. A palmtop without its system starts from the card of FreeDOS and gets it back. */
    @GameTest(template = "empty", timeoutTicks = 4000, batch = "palmtopFreedos")
    public static void installsFreedosFromACard(GameTestHelper test) {
        net.minecraft.server.level.ServerPlayer player = ComputerTests.enter(test);
        player.setItemInHand(InteractionHand.MAIN_HAND, Registry.PALMTOP_ITEM.toStack());
        PalmtopBlockEntity palmtop = putDown(test, player, FIRST);
        click(test, player, palmtop);
        test.startSequence()
                .thenWaitUntil(() -> see(test, palmtop, "C:\\>"))
                .thenExecute(() -> type(palmtop, "del fdconfig.sys\r"))
                .thenIdle(60)
                .thenExecute(() -> type(palmtop, "del command.com\r"))
                .thenIdle(60)
                .thenExecute(() -> type(palmtop, "echo gone\r"))
                .thenWaitUntil(() -> see(test, palmtop, "gone   "))
                .thenExecute(() -> {
                    player.setItemInHand(InteractionHand.MAIN_HAND, Registry.MEMORY_CARD_FREEDOS.toStack());
                    ComputerTests.click(player, palmtop.getBlockPos(), net.minecraft.core.Direction.UP, 0.1);
                    test.assertTrue(palmtop.hasCard(), "no card");
                    palmtop.reset();
                })
                .thenWaitUntil(() -> see(test, palmtop, "Your choice:"))
                .thenIdle(20)
                .thenExecute(() -> type(palmtop, "\r"))
                .thenWaitUntil(() -> see(test, palmtop, "Take out the card now"))
                .thenIdle(20)
                .thenExecute(() -> {
                    palmtop.ejectCard(player);
                    test.assertTrue(!palmtop.hasCard(), "the card is still there");
                    type(palmtop, "\r");
                })
                .thenWaitUntil(() -> see(test, palmtop, "D: portable drive"))
                .thenWaitUntil(() -> see(test, palmtop, "C:\\>"))
                .thenSucceed();
    }

    /** Two of them on a serial cable. */
    @GameTest(template = "empty", timeoutTicks = 3000, batch = "palmtopCable")
    public static void talksOverItsPort(GameTestHelper test) {
        Player player = test.makeMockPlayer(GameType.SURVIVAL);
        PalmtopBlockEntity[] both = new PalmtopBlockEntity[2];
        for (int i = 0; i < 2; i++) {
            player.setItemInHand(InteractionHand.MAIN_HAND, Registry.PALMTOP_ITEM.toStack());
            both[i] = putDown(test, player, i == 0 ? FIRST : SECOND);
            click(test, player, both[i]);
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, Registry.SERIAL_CABLE.toStack());
        click(test, player, both[0]);
        click(test, player, both[1]);
        test.assertTrue(both[0].serial().cable(0) != null && player.getMainHandItem().isEmpty(), "no cable");
        test.startSequence()
                .thenWaitUntil(() -> {
                    see(test, both[0], "C:\\>");
                    see(test, both[1], "C:\\>");
                })
                .thenExecute(() -> {
                    type(both[0], "term\r");
                    type(both[1], "term\r");
                })
                .thenWaitUntil(() -> {
                    see(test, both[0], "Esc quits");
                    see(test, both[1], "Esc quits");
                })
                .thenExecute(() -> type(both[0], "hello"))
                .thenWaitUntil(() -> see(test, both[1], "hello"))
                .thenExecute(() -> {
                    player.setItemInHand(InteractionHand.MAIN_HAND, Registry.SCREWDRIVER.toStack());
                    click(test, player, both[1]);
                    test.assertTrue(both[0].serial().cable(0) == null && player.getInventory().countItem(Registry.SERIAL_CABLE.get()) == 1, "cable");
                })
                .thenSucceed();
    }

    /** About two hours of play on the battery and as long at an adapter for 12 V. */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "palmtopPower")
    public static void batteryLastsForTwoHours(GameTestHelper test) {
        Player player = test.makeMockPlayer(GameType.SURVIVAL);
        ItemStack item = Registry.PALMTOP_ITEM.toStack();
        Rechargeable battery = (Rechargeable) item.getItem();
        battery.fill(item, 1000, 1_000_000);
        int minutes = 0;
        for (; Rechargeable.charge(item) > 0 && minutes < 1000; minutes++) {
            Rechargeable.drain(item, PalmtopBlockEntity.WATTS / 60, 1200);
        }
        test.assertTrue(minutes > 90 && minutes < 150, "it lasts for " + minutes + " minutes");
        if (TestPower.exists()) {
            int charging = 0;
            for (; Rechargeable.percent(item) < 95 && charging < 1000; charging++) {
                battery.fill(item, battery.wantedWatts(item), 1200 / PalmtopBlockEntity.SLOWER);
            }
            tactcraft.mod.TactCraft.LOG.info("The palmtop runs for {} minutes and charges in {}", minutes, charging);
            test.assertTrue(charging > 90 && charging < 150, "it charges in " + charging + " minutes");
            Rechargeable.drain(item, Rechargeable.charge(item) / 2, 72_000);
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        PalmtopBlockEntity palmtop = putDown(test, player, FIRST);
        TestPower.connect(test.getLevel(), test.absolutePos(FIRST), net.minecraft.core.Direction.NORTH, palmtop.getBlockPos());
        click(test, player, palmtop);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(palmtop.mains().isPresent() && palmtop.isOn(), "no power"))
                .thenIdle(40)
                .thenExecute(() -> {
                    double watts = palmtop.mains().watts();
                    tactcraft.mod.TactCraft.LOG.info("The palmtop takes {} W", watts);
                    test.assertTrue(!TestPower.exists() || watts > 9 && watts < 22, "it takes " + watts + " W");
                })
                .thenSucceed();
    }
}
