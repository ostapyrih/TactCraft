package tactcraft.mod.test;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.DeferredItem;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.network.RadioPayload;
import tactcraft.mod.walkie.Band;
import tactcraft.mod.walkie.ChargerBlockEntity;
import tactcraft.mod.walkie.WalkieItem;
import tactcraft.mod.walkie.WalkieSettings;
import tactcraft.mod.walkie.Rechargeable;
import tactcraft.mod.walkie.Walkies;

/** Each test has its own batch: radios so close together disturb each other even on distant channels. */
@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class WalkieTests {
    private WalkieTests() { }

    private static ServerPlayer player(GameTestHelper test, int x, DeferredItem<WalkieItem> set, int channel, int squelch) {
        ServerPlayer player = test.makeMockServerPlayerInLevel();
        Vec3 at = test.absoluteVec(new Vec3(x + 0.5, 2, 1.5));
        player.moveTo(at.x, at.y, at.z);
        ItemStack stack = set.toStack();
        stack.set(Registry.WALKIE.get(), new WalkieSettings(true, channel, 5, squelch));
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        return player;
    }

    private static void talk(ServerPlayer player) {
        player.gameMode.useItem(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
    }

    private static boolean hears(ServerPlayer listener, ServerPlayer speaker, Band band) {
        return Walkies.listeners(speaker.getUUID()).contains(new Walkies.Listener(listener.getUUID(), band, null));
    }

    /** One talks, only those on the same channel hear it, and nobody hears while talking. */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "walkiesTalkOnTheirChannel")
    public static void walkiesTalkOnTheirChannel(GameTestHelper test) {
        ServerPlayer a = player(test, 0, Registry.WALKIE_UHF, 311, 1), b = player(test, 2, Registry.WALKIE_UHF, 311, 1),
                other = player(test, 4, Registry.WALKIE_UHF, 95, 0);
        double full = WalkieItem.charge(b.getMainHandItem());
        test.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    test.assertFalse(Walkies.state(b, Band.UHF).open(), "squelch lets noise through");
                    test.assertTrue(Walkies.state(other, Band.UHF).open(), "squelch 0 has to hiss");
                    test.assertTrue(Walkies.state(b, Band.VHF) == null, "a band without a set");
                    talk(a);
                    test.assertTrue(a.isUsingItem(), "not talking");
                })
                .thenIdle(10)
                .thenWaitUntil(() -> {
                    RadioPayload state = Walkies.state(b, Band.UHF);
                    test.assertTrue(hears(b, a, Band.UHF) && state.open() && state.quality() == 100 && state.meter() == 9, "b: " + state);
                    test.assertTrue(Walkies.state(a, Band.UHF).talking() && !Walkies.state(a, Band.UHF).open(), "a does not talk");
                    test.assertFalse(hears(other, a, Band.UHF), "wrong channel hears it");
                })
                .thenExecute(() -> {
                    talk(b);
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    test.assertFalse(hears(b, a, Band.UHF) || hears(a, b, Band.UHF), "heard while talking");
                    a.releaseUsingItem();
                })
                .thenIdle(10)
                .thenWaitUntil(() -> test.assertTrue(hears(a, b, Band.UHF), "a does not hear b"))
                .thenExecute(() -> {
                    // Somebody else on the same channel at the same strength ruins it.
                    other.getMainHandItem().set(Registry.WALKIE.get(), new WalkieSettings(true, 311, 5, 1));
                })
                .thenIdle(10)
                .thenExecute(() -> talk(other))
                .thenIdle(50)
                .thenExecute(() -> {
                    test.assertTrue(Walkies.state(a, Band.UHF).quality() < 60, "two at once: " + Walkies.state(a, Band.UHF));
                    test.assertTrue(WalkieItem.charge(b.getMainHandItem()) < full - 0.001, "the battery does not drain");
                    b.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    b.stopUsingItem();
                })
                .thenIdle(10)
                .thenWaitUntil(() -> {
                    test.assertTrue(Walkies.state(b, Band.UHF) == null, "radio without a radio");
                    test.assertTrue(hears(a, other, Band.UHF), "still jammed");
                })
                .thenExecute(() -> {
                    a.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    other.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    List.of(a, b, other).forEach(p -> p.getServer().getPlayerList().remove(p));
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 300, batch = "chargerFillsTheBattery")
    public static void chargerFillsTheBattery(GameTestHelper test) {
        BlockPos pos = test.absolutePos(new BlockPos(2, 1, 2));
        ServerPlayer player = player(test, 1, Registry.WALKIE_CB, 0, 1);
        Rechargeable.drain(player.getMainHandItem(), 100, 72_000);
        test.getLevel().setBlockAndUpdate(pos, Registry.CHARGER.get().defaultBlockState());
        ChargerBlockEntity charger = (ChargerBlockEntity) test.getLevel().getBlockEntity(pos);
        TestPower.connect(test.getLevel(), pos, Direction.NORTH, pos);
        test.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    test.assertTrue(WalkieItem.charge(player.getMainHandItem()) == 0, "not empty: " + WalkieItem.charge(player.getMainHandItem()));
                    test.assertTrue(Walkies.state(player, Band.CB) == null, "works without power");
                    talk(player);
                    test.assertFalse(player.isUsingItem(), "talks without power");
                    ComputerTests.click(player, pos, Direction.UP, 0.1);
                    test.assertTrue(player.getMainHandItem().isEmpty() && !charger.content().isEmpty(), "not in the charger");
                })
                .thenIdle(120)
                .thenExecute(() -> {
                    ComputerTests.click(player, pos, Direction.UP, 0.1);
                    test.assertTrue(charger.content().isEmpty(), "still in the charger");
                    test.assertTrue(player.getInventory().items.stream().anyMatch(
                            s -> s.getItem() instanceof WalkieItem && WalkieItem.charge(s) > 0.02), "not charged");
                    player.getServer().getPlayerList().remove(player);
                })
                .thenSucceed();
    }
}
