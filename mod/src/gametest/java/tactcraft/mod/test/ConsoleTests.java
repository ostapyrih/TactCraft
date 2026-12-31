package tactcraft.mod.test;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import tactcraft.console.Simeiko;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.console.ConsoleBlock;
import tactcraft.mod.console.ConsoleBlockEntity;
import tactcraft.mod.tv.TvBlockEntity;
import tactcraft.mod.tv.TvInput;
import tactcraft.mod.tv.TvKey;

@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class ConsoleTests {
    private static final BlockPos TV = new BlockPos(1, 1, 1), CONSOLE = new BlockPos(3, 1, 1);

    private static void hold(ServerPlayer player, ItemStack stack) { player.setItemInHand(InteractionHand.MAIN_HAND, stack); }

    private static void press(ServerPlayer player, BlockPos console, int button) {
        AABB box = ConsoleBlock.BUTTONS.get(button);
        ComputerTests.click(player, console, Direction.NORTH, box.getCenter().x, box.getCenter().y);
    }

    private static ConsoleBlockEntity place(GameTestHelper test, TvBlockEntity[] tv, boolean wooden) {
        test.setBlock(TV, wooden ? Registry.TV_WOODEN.get() : Registry.TV_COLOR.get());
        test.setBlock(CONSOLE, Registry.CONSOLE.get());
        BlockPos at = test.absolutePos(TV), console = test.absolutePos(CONSOLE);
        tv[0] = (TvBlockEntity) test.getLevel().getBlockEntity(at);
        TestPower.connect(test.getLevel(), at, Direction.NORTH, at);
        if (TestPower.exists()) {
            TestPower.plugIn(test.getLevel(), at, Direction.NORTH, 1, console);
        }
        return (ConsoleBlockEntity) test.getLevel().getBlockEntity(console);
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void twoPlayOnOneTelevision(GameTestHelper test) {
        TvBlockEntity[] set = new TvBlockEntity[1];
        ConsoleBlockEntity console = place(test, set, true);
        BlockPos pos = console.getBlockPos(), tv = set[0].getBlockPos();
        ServerPlayer player = ComputerTests.enter(test), friend = ComputerTests.enter(test);
        TestClient one = new TestClient(player), two = new TestClient(friend);
        friend.moveTo(friend.position().add(60, 0, 0));
        test.onEachTick(() -> {
            one.receive();
            two.receive();
        });
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(console.mains().isPresent() && set[0].mains().isPresent(), "no power"))
                .thenExecute(() -> {
                    hold(player, Registry.TV_ANTENNA_CABLE.toStack());
                    ComputerTests.click(player, tv, Direction.WEST, 0.3);
                    ComputerTests.click(player, pos, Direction.WEST, 0.1);
                    test.assertTrue(pos.equals(set[0].source(TvInput.ANTENNA)) && tv.equals(console.television(TvInput.ANTENNA)), "should be connected");
                    ComputerTests.click(player, pos, Direction.NORTH, 4, 2);
                    one.receive();
                    test.assertTrue(one.gamepad < 0, "there is no gamepad yet");
                    hold(player, Registry.CONSOLE_GAMEPAD.toStack(2));
                    ComputerTests.click(player, pos, Direction.UP, 0.25);
                    ComputerTests.click(player, pos, Direction.UP, 0.25);
                    test.assertTrue(console.isPlugged(0) && console.isPlugged(1) && player.getMainHandItem().isEmpty(), "both gamepads");
                    hold(player, Registry.CARTRIDGE_SNAKE.toStack());
                    ComputerTests.click(player, pos, Direction.UP, 0.25);
                    test.assertTrue(test.getLevel().getBlockState(pos).getValue(ConsoleBlock.LOADED), "the cartridge is in it");
                    press(player, pos, 0);
                    test.assertTrue(console.isLit(), "should be on");
                    set[0].press(TvKey.POWER, player);
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    test.assertTrue(one.game == null && console.gameTicks() == 0, "the television is on another channel");
                    set[0].press(TvKey.CHANNEL_3, player);
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    test.assertTrue(one.game != null && console.problem() == null, "should see the game");
                    test.assertTrue(two.game == null, "too far away");
                    ComputerTests.click(player, tv, Direction.NORTH, 9.5, 8);
                    one.receive();
                    test.assertTrue(one.gamepad == 0, "a click on the picture gives the first gamepad");
                    one.press(console, Simeiko.SELECT);
                })
                .thenIdle(4)
                .thenExecute(() -> one.press(console, 0))
                .thenIdle(4)
                .thenExecute(() -> one.press(console, Simeiko.START))
                .thenIdle(4)
                .thenExecute(() -> {
                    one.press(console, 0);
                    friend.moveTo(player.position());
                })
                .thenIdle(8)
                .thenExecute(() -> {
                    test.assertTrue(two.game != null && two.tick == one.tick && two.game.checksum() == one.game.checksum(), "who comes later sees the same");
                    ComputerTests.click(friend, pos, Direction.NORTH, 4, 2);
                    two.receive();
                    test.assertTrue(two.gamepad == 1, "the second gamepad");
                    two.press(console, Simeiko.UP);
                })
                .thenIdle(12)
                .thenExecute(() -> two.press(console, 0))
                .thenIdle(210)
                .thenExecute(() -> {
                    test.assertTrue(two.tick == one.tick && two.game.checksum() == one.game.checksum(), "both had the same buttons");
                    CompoundTag saved = console.saveWithoutMetadata(test.getLevel().registryAccess()).getCompound("game");
                    test.assertTrue(saved.getByteArray("state").length > 100 && saved.getByteArray("ticks").length < 210 * 3,
                            "the first one has sent a state: " + saved.getByteArray("state").length + ", " + saved.getByteArray("ticks").length);
                    player.moveTo(player.position().add(60, 0, 0));
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    test.assertTrue(one.game == null && two.game != null, "the first one has gone");
                    test.assertTrue(console.hand(0) == null && two.tick == console.gameTicks(), "the gamepad has fallen, the game goes on");
                    friend.moveTo(friend.position().add(60, 0, 0));
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    int ticks = console.gameTicks();
                    test.runAfterDelay(20, () -> {
                        test.assertTrue(console.gameTicks() == ticks, "nobody looks, so it waits");
                        // As after a restart of the server
                        CompoundTag saved = console.saveWithoutMetadata(test.getLevel().registryAccess());
                        ConsoleBlockEntity again = new ConsoleBlockEntity(pos, console.getBlockState());
                        again.loadWithComponents(saved, test.getLevel().registryAccess());
                        test.assertTrue(again.saveWithoutMetadata(test.getLevel().registryAccess()).getCompound("game").equals(saved.getCompound("game")) && again.gameTicks() >= 0,
                                "the game is saved");
                        ComputerTests.leave(test, player);
                        ComputerTests.leave(test, friend);
                        test.succeed();
                    });
                });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void consoleOnTheColourSet(GameTestHelper test) {
        TvBlockEntity[] set = new TvBlockEntity[1];
        ConsoleBlockEntity console = place(test, set, false);
        BlockPos pos = console.getBlockPos(), tv = set[0].getBlockPos();
        ServerPlayer player = ComputerTests.enter(test);
        TestClient client = new TestClient(player);
        test.onEachTick(client::receive);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(console.mains().isPresent() && set[0].mains().isPresent(), "no power"))
                .thenExecute(() -> {
                    hold(player, Registry.AV_CABLE.toStack());
                    ComputerTests.click(player, pos, Direction.WEST, 0.1);
                    ComputerTests.click(player, tv, Direction.WEST, 0.3);
                    test.assertTrue(pos.equals(set[0].source(TvInput.RCA)) && set[0].hasConsoleSound(), "should be connected");
                    hold(player, Registry.AUDIO_RCA_CABLE.toStack());
                    ComputerTests.click(player, tv, Direction.WEST, 0.3);
                    test.assertTrue(tactcraft.mod.block.Cables.held(player) == null, "the console has the white and the red socket");
                    hold(player, Registry.CARTRIDGE_WRITTEN.toStack());
                    ComputerTests.click(player, pos, Direction.UP, 0.25);
                    test.assertFalse(test.getLevel().getBlockState(pos).getValue(ConsoleBlock.LOADED), "nothing is on it");
                    ItemStack forged = Registry.CARTRIDGE_WRITTEN.toStack();
                    forged.set(Registry.CARTRIDGE_FILE.get(), "../../server.properties");
                    hold(player, forged);
                    ComputerTests.click(player, pos, Direction.UP, 0.25);
                    test.assertFalse(test.getLevel().getBlockState(pos).getValue(ConsoleBlock.LOADED), "files are off");
                    hold(player, Registry.CARTRIDGE_BRICKS.toStack());
                    ComputerTests.click(player, pos, Direction.UP, 0.25);
                    press(player, pos, 0);
                    set[0].press(TvKey.POWER, player);
                    set[0].press(TvKey.INPUT, player);
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    test.assertTrue(client.game != null && client.tick > 5, "should see the game");
                    long before = client.game.checksum();
                    press(player, pos, 1);
                    test.assertTrue(before == client.game.checksum(), "not yet");
                    if (TestPower.exists()) {
                        test.assertTrue(Math.abs(console.mains().watts() - 7) < 1, console.mains().watts() + " W");
                    }
                    hold(player, ItemStack.EMPTY);
                    ComputerTests.click(player, pos, Direction.UP, 0.45);
                    test.assertTrue(player.getMainHandItem().is(Registry.CARTRIDGE_BRICKS.get()) || player.getInventory().contains(new ItemStack(Registry.CARTRIDGE_BRICKS.get()))
                            || player.getInventory().hasAnyMatching(s -> s.is(Registry.CARTRIDGE_BRICKS.get())), "the cartridge is back");
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    test.assertTrue(client.game == null, "no cartridge, no game");
                    test.getLevel().destroyBlock(pos, true);
                })
                .thenIdle(8)
                .thenExecute(() -> {
                    test.assertTrue(set[0].source(TvInput.RCA) == null, "the cable has come off");
                    test.assertItemEntityPresent(Registry.CONSOLE.asItem(), CONSOLE, 3);
                    ComputerTests.leave(test, player);
                })
                .thenSucceed();
    }
}
