package tactcraft.mod.test;

import static tactcraft.mod.test.ComputerTests.click;
import static tactcraft.mod.test.ComputerTests.enter;
import static tactcraft.mod.test.ComputerTests.leave;
import static tactcraft.mod.test.ComputerTests.see;
import static tactcraft.mod.test.ComputerTests.type;
import static tactcraft.mod.test.PhoneTests.clickAt;
import static tactcraft.mod.test.PhoneTests.dial;
import static tactcraft.mod.test.PhoneTests.emptyHand;
import static tactcraft.mod.test.PhoneTests.exchange;
import static tactcraft.mod.test.PhoneTests.hold;
import static tactcraft.mod.test.PhoneTests.phone;
import static tactcraft.mod.test.PhoneTests.wire;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.DeferredItem;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.telephone.Conversations;
import tactcraft.mod.telephone.ExchangeBlockEntity;
import tactcraft.mod.telephone.ExchangeSockets;
import tactcraft.mod.telephone.PhoneBlockEntity;
import tactcraft.telephone.Tone;

@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class LineTests {
    private static void holdMany(ServerPlayer player, DeferredItem<? extends Item> item, int count) {
        player.setItemInHand(InteractionHand.MAIN_HAND, item.toStack(count));
    }

    private static BlockPos put(GameTestHelper test, BlockPos pos, Block block) {
        test.getLevel().setBlockAndUpdate(pos, block.defaultBlockState());
        return pos;
    }

    private static void clickLine(ServerPlayer player, ExchangeBlockEntity exchange, int line) {
        clickAt(player, exchange.getBlockPos(), Direction.NORTH, ExchangeSockets.socket(Direction.NORTH, line));
    }

    /** Two lines from an exchange over two poles, one of them through a box; then a pole falls and is put up again. */
    @GameTest(template = "empty")
    public static void linesGoOverPoles(GameTestHelper test) {
        ServerPlayer player = enter(test);
        BlockPos at = test.absolutePos(ComputerTests.POS);
        ExchangeBlockEntity exchange = exchange(player, at);
        BlockPos pole = put(test, at.above(2), Registry.PHONE_POLE.get());
        ItemStack arm = new ItemStack(Registry.PHONE_POLE_TOP.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, arm);
        click(player, pole, Direction.WEST, 0.3);
        BlockPos first = pole.above();
        test.assertTrue(test.getLevel().getBlockState(first).is(Registry.PHONE_POLE_TOP.get()), "the crossarm goes to the top");
        BlockPos second = put(test, at.west(2).above(3), Registry.PHONE_POLE_TOP.get());
        BlockPos box = put(test, at.west(2), Registry.PHONE_JUNCTION_BOX.get());
        PhoneBlockEntity one = phone(player, at.west(), true, Direction.NORTH), two = phone(player, at.above(), false, Direction.NORTH);

        holdMany(player, Registry.PHONE_CABLE, 8);
        clickLine(player, exchange, 4);
        click(player, first, Direction.WEST, 0.3);
        click(player, second, Direction.WEST, 0.3);
        click(player, box, Direction.WEST, 0.3);
        click(player, one.getBlockPos(), Direction.NORTH, 0.1);
        test.assertTrue(player.getMainHandItem().getCount() == 4, "four cables should be used");
        test.assertTrue(at.equals(one.exchangePos()) && one.line() == 4 && one.getBlockPos().equals(exchange.device(4)), "the first line");

        click(player, two.getBlockPos(), Direction.NORTH, 0.1);  // the other way round, and it must not mix with the first
        click(player, second, Direction.WEST, 0.3);
        click(player, first, Direction.WEST, 0.3);
        clickLine(player, exchange, 9);
        test.assertTrue(two.line() == 9 && two.getBlockPos().equals(exchange.device(9)) && one.line() == 4, "the second line");

        hold(player, Registry.PHONE_CABLE);
        click(player, one.getBlockPos(), Direction.NORTH, 0.1);
        test.assertFalse(player.getMainHandItem().isEmpty(), "it has a cable");

        test.getLevel().destroyBlock(first, false);
        test.assertTrue(one.exchangePos() == null && two.exchangePos() == null && exchange.device(4) == null
                && exchange.device(9) == null, "both lines are cut");
        test.assertTrue(exchange.wires().all().isEmpty() && one.wires().get(0) != null, "only cables at the pole fall");

        put(test, first, Registry.PHONE_POLE_TOP.get());
        holdMany(player, Registry.PHONE_CABLE, 2);
        clickLine(player, exchange, 5);
        click(player, first, Direction.WEST, 0.3);
        click(player, second, Direction.WEST, 0.3);  // joins the first of the two that wait there
        test.assertTrue(at.equals(one.exchangePos()) && one.line() == 5 && two.exchangePos() == null, "the line should be whole again");

        hold(player, Registry.SCREWDRIVER);
        click(player, box, Direction.WEST, 0.3);
        test.assertTrue(one.exchangePos() == null && one.wires().get(0) == null, "the box is empty");
        test.assertTrue(player.getInventory().countItem(Registry.PHONE_CABLE.get()) == 2, "two cables should come back");
        leave(test, player);
        test.succeed();
    }

    /** One thick cable for twelve lines. */
    @GameTest(template = "empty")
    public static void thickCableCarriesTwelveLines(GameTestHelper test) {
        ServerPlayer player = enter(test);
        BlockPos at = test.absolutePos(ComputerTests.POS);
        ExchangeBlockEntity exchange = exchange(player, at);
        BlockPos pole = put(test, at.above(3), Registry.PHONE_POLE_TOP.get()), box = put(test, at.west(2), Registry.PHONE_DISTRIBUTION_BOX.get());
        PhoneBlockEntity phone = phone(player, at.west(), true, Direction.NORTH), other = phone(player, at.above(), true, Direction.NORTH);
        hold(player, Registry.PHONE_CABLE);
        click(player, other.getBlockPos(), Direction.NORTH, 0.1);
        clickLine(player, exchange, 0);

        holdMany(player, Registry.PHONE_CABLE_MULTI, 3);
        clickLine(player, exchange, 3);
        test.assertTrue(exchange.wires().all().size() == 1, "line 1 is in the way");
        clickLine(player, exchange, 20);
        click(player, pole, Direction.WEST, 0.3);
        click(player, box, Direction.WEST, 0.5);
        test.assertTrue(player.getMainHandItem().getCount() == 1 && exchange.isTaken(12) && exchange.isTaken(23) && !exchange.isTaken(11),
                "the thick cable takes twelve sockets");
        hold(player, Registry.PHONE_CABLE);
        clickAt(player, box, Direction.NORTH, new Vec3(1 - (3.6 + 0.8 * 2) / 16, 0.2, 0.75));
        click(player, phone.getBlockPos(), Direction.NORTH, 0.1);
        test.assertTrue(at.equals(phone.exchangePos()), "no line");
        test.assertTrue(phone.line() == 14 || phone.line() == 21, "the socket under the cross-hair, but it is " + phone.line());
        int line = phone.line();
        test.assertTrue(phone.getBlockPos().equals(exchange.device(line)), "the exchange should know");
        hold(player, Registry.SCREWDRIVER);
        clickLine(player, exchange, 17);
        test.assertTrue(phone.exchangePos() == null && exchange.device(line) == null && !exchange.isTaken(12), "all twelve are off");
        test.assertTrue(player.getInventory().countItem(Registry.PHONE_CABLE_MULTI.get()) == 1, "one thick cable should come back");
        test.assertTrue(at.equals(other.exchangePos()), "line 1 stays");
        test.getLevel().destroyBlock(box, false);
        leave(test, player);
        test.succeed();
    }

    /** Two exchanges, one computer: a call over the trunk with voices in both directions. */
    @GameTest(template = "empty", timeoutTicks = 12_000)
    public static void trunkJoinsTwoExchanges(GameTestHelper test) {
        BlockPos at = test.absolutePos(ComputerTests.POS);
        ServerPlayer anna = enter(test), bohdan = enter(test);
        PcCaseBlockEntity pc = PhoneTests.computer(anna, at, Registry.FLOPPY_PBX);
        TestComputer.put(pc, 11, Registry.CARD_SERIAL);
        ExchangeBlockEntity one = exchange(anna, at.west()), two = exchange(anna, at.west().above());
        for (ExchangeBlockEntity exchange : new ExchangeBlockEntity[] {one, two}) {
            hold(anna, Registry.SERIAL_CABLE);
            click(anna, exchange.getBlockPos(), Direction.SOUTH, 0.2);
            click(anna, at, Direction.SOUTH, 0.2);
            hold(anna, Registry.EXCHANGE_BATTERY);
            click(anna, exchange.getBlockPos(), Direction.SOUTH, 0.5);
        }
        hold(anna, Registry.TRUNK_CABLE);
        click(anna, one.getBlockPos(), Direction.SOUTH, 0.3);
        click(anna, two.getBlockPos(), Direction.SOUTH, 0.3);
        test.assertTrue(anna.getMainHandItem().isEmpty(), "no trunk");
        PhoneBlockEntity first = phone(anna, at.west().above(2), false, Direction.EAST), second = phone(anna, at.above(3), false, Direction.SOUTH);
        wire(anna, first, one, 0);
        wire(bohdan, second, two, 1);

        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(pc.mains().isPresent() && one.isOn() && two.isOn(), "no power"))
                .thenExecute(() -> pc.togglePower(anna))
                .thenWaitUntil(() -> see(test, pc, "Press any key"))
                .thenExecute(() -> type(pc, 0x01, 0x81))
                .thenWaitUntil(() -> see(test, pc, "A:\\>"))
                .thenExecute(() -> PhoneTests.startSecondDrive(pc, "pbx 12"))
                .thenWaitUntil(() -> {
                    see(test, pc, "COM1 TRUNK ON");
                    see(test, pc, "COM2 TRUNK ON");
                })
                .thenExecute(() -> {
                    emptyHand(anna);
                    emptyHand(bohdan);
                    click(anna, first.getBlockPos(), Direction.UP, 0.4);
                })
                .thenWaitUntil(() -> test.assertTrue(first.tone() == Tone.DIAL, "no dial tone"))
                .thenExecute(() -> dial(anna, first, "202"))
                .thenWaitUntil(() -> test.assertTrue(first.tone() == Tone.RINGING, "it should ring"))
                .thenExecute(() -> click(bohdan, second.getBlockPos(), Direction.UP, 0.4))
                .thenWaitUntil(() -> test.assertTrue(bohdan.getUUID().equals(Conversations.listener(anna.getUUID()))
                        && anna.getUUID().equals(Conversations.listener(bohdan.getUUID())), "they should hear each other"))
                .thenExecute(() -> click(anna, first.getBlockPos(), Direction.WEST, 0.1))
                .thenWaitUntil(() -> test.assertTrue(second.tone() == Tone.BUSY, "Bohdan should notice"))
                .thenExecute(() -> {
                    test.assertTrue(Conversations.listener(bohdan.getUUID()) == null, "nobody listens any more");
                    hold(anna, Registry.SCREWDRIVER);
                    clickAt(anna, one.getBlockPos(), Direction.SOUTH, new Vec3(0.5, 3 / 16.0, 15 / 16.0));
                    test.assertTrue(anna.getInventory().countItem(Registry.TRUNK_CABLE.get()) == 1, "the trunk should come off");
                })
                .thenWaitUntil(() -> see(test, pc, "TRUNK OFF"))
                .thenExecute(() -> {
                    leave(test, anna);
                    leave(test, bohdan);
                })
                .thenSucceed();
    }
}
