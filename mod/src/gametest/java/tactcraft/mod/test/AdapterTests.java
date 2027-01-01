package tactcraft.mod.test;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.power.MainsPower;

/** Small devices run on a power adapter for 12 V, those that need more on a stronger one. */
@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class AdapterTests {
    private static final BlockPos SOCKET = new BlockPos(1, 1, 1);
    /** As far from the socket as the cord reaches. */
    private static final BlockPos DEVICE = new BlockPos(2, 1, 5);

    private static Map<Block, Integer> volts() {
        Map<Block, Integer> volts = new LinkedHashMap<>();
        for (Block block : new Block[] {Registry.RADIO_MODEM.get(), Registry.PHONE_MODEM.get(), Registry.NETWORK_HUB.get(), Registry.CONSOLE.get(),
                Registry.SPEAKERS.get(), Registry.CHIP_PROGRAMMER.get()}) {
            volts.put(block, 12);
        }
        volts.put(Registry.ENDER_ARCHIVE.get(), 16);
        volts.put(Registry.NETWORK_SWITCH.get(), 21);
        volts.put(Registry.CHARGER.get(), 24);
        volts.put(Registry.MICROWAVE_DISH.get(), 24);
        return volts;
    }

    /** The adapter that is the easiest to take by mistake. */
    private static int neighbour(int volts) { return volts == 24 ? 21 : volts == 21 ? 18 : volts == 16 ? 12 : 9; }

    private static MainsPower mains(GameTestHelper test) {
        return ((MainsPower.Appliance) test.getLevel().getBlockEntity(test.absolutePos(DEVICE))).mains();
    }

    private static void each(GameTestHelper test, boolean right) {
        if (!TestPower.exists()) {
            test.succeed();
            return;
        }
        var steps = test.startSequence();
        volts().forEach((block, volts) -> steps.thenExecute(() -> {
            test.setBlock(DEVICE, block);
            TestPower.connectAdapter(test.getLevel(), test.absolutePos(SOCKET), Direction.NORTH, test.absolutePos(DEVICE), right ? volts : neighbour(volts));
        }).thenIdle(15).thenExecute(() -> {
            MainsPower mains = mains(test);
            TactCraft.LOG.info("{} on {} V takes {} W", block, right ? volts : neighbour(volts), mains.watts());
            test.assertTrue(mains.isPresent() == right, block + (right ? " does not run on " : " runs on the wrong ") + "adapter");
            TestPower.unplugAll(test.getLevel(), test.absolutePos(SOCKET), Direction.NORTH);
            test.setBlock(DEVICE, net.minecraft.world.level.block.Blocks.AIR);
        }).thenIdle(3));
        steps.thenSucceed();
    }

    /** Someone tried an adapter with far too many volts. The right one has to work afterwards. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void recoverFromTooManyVolts(GameTestHelper test) {
        if (!TestPower.exists()) {
            test.succeed();
            return;
        }
        var steps = test.startSequence();
        volts().forEach((block, volts) -> {
            if (volts > 16) {
                return;
            }
            steps.thenExecute(() -> {
                test.setBlock(DEVICE, block);
                TestPower.connectAdapter(test.getLevel(), test.absolutePos(SOCKET), Direction.NORTH, test.absolutePos(DEVICE), 24);
            }).thenIdle(15).thenExecute(() -> {
                test.assertFalse(mains(test).isPresent(), block + " runs on 24 V");
                TestPower.unplugAll(test.getLevel(), test.absolutePos(SOCKET), Direction.NORTH);
            }).thenIdle(3).thenExecute(() -> TestPower.connectAdapter(test.getLevel(), test.absolutePos(SOCKET), Direction.NORTH,
                    test.absolutePos(DEVICE), volts)).thenIdle(30).thenExecute(() -> {
                test.assertTrue(mains(test).isPresent(), block + " stays off after 24 V");
                TestPower.unplugAll(test.getLevel(), test.absolutePos(SOCKET), Direction.NORTH);
                test.setBlock(DEVICE, net.minecraft.world.level.block.Blocks.AIR);
            }).thenIdle(3);
        });
        steps.thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void runOnTheirAdapter(GameTestHelper test) { each(test, true); }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void refuseTheOtherVoltage(GameTestHelper test) { each(test, false); }
}
