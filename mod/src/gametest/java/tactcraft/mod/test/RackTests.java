package tactcraft.mod.test;

import static tactcraft.mod.test.ComputerTests.click;
import static tactcraft.mod.test.ComputerTests.enter;
import static tactcraft.mod.test.ComputerTests.leave;
import static tactcraft.mod.test.ComputerTests.see;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.PeripheralBlockEntity;
import tactcraft.mod.block.PeripheralBlockEntity.Port;
import tactcraft.mod.block.RackLayout;
import tactcraft.mod.block.RackServer;
import tactcraft.mod.block.SerialPeer;
import tactcraft.mod.block.ServerRackBlock;
import tactcraft.mod.block.ServerRackBlockEntity;
import tactcraft.mod.computer.CaseInventory;
import tactcraft.mod.computer.CaseType;
import tactcraft.mod.ethernet.Coax;

/** A server rack with everything in it. */
@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class RackTests {
    private static final int CARD = 11 - 7, COM = 9 - 7;

    private static void hold(ServerPlayer player, ItemLike item) { player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item)); }

    static ServerRackBlockEntity rack(Level level, BlockPos pos) {
        var state = Registry.SERVER_RACK.get().defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        level.setBlockAndUpdate(pos.above(), state.setValue(ServerRackBlock.HALF, DoubleBlockHalf.UPPER));
        TestPower.connect(level, pos, Direction.NORTH, pos);
        return (ServerRackBlockEntity) level.getBlockEntity(pos);
    }

    /** Points at the middle of something in front. */
    static void front(ServerPlayer player, BlockPos rack, RackLayout.Kind kind, int shelf) { front(player, rack, RackLayout.place(kind, shelf)); }

    static void front(ServerPlayer player, BlockPos rack, AABB what) { point(player, rack, what, Direction.NORTH); }

    static void back(ServerPlayer player, BlockPos rack, AABB what) { point(player, rack, what, Direction.SOUTH); }

    private static void point(ServerPlayer player, BlockPos rack, AABB what, Direction side) {
        Vec3 at = what.getCenter();
        BlockPos pos = at.y >= 16 ? rack.above() : rack;
        click(player, pos, side, side == Direction.NORTH ? at.x : 16 - at.x, at.y % 16);
    }

    /** Takes a tower as it is with a screwdriver, and leaves nothing of it. */
    static ItemStack take(ServerPlayer player, BlockPos pos) {
        hold(player, Registry.SCREWDRIVER);
        player.setShiftKeyDown(true);
        click(player, pos, Direction.UP, 0.2);
        player.setShiftKeyDown(false);
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (player.getInventory().getItem(i).is(Registry.SERVER_TOWER.asItem())) {
                return player.getInventory().removeItemNoUpdate(i);
            }
        }
        throw new IllegalStateException("no server");
    }

    private static Coax.State state(RackServer server) { return server.network().state(CARD); }

    /** Two servers reach each other in a rack until its hub is taken out. */
    @GameTest(template = "empty", timeoutTicks = 12_000)
    public static void rackConnectsItsServers(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos pos = test.absolutePos(ComputerTests.POS);
        ServerPlayer player = enter(test);
        ServerRackBlockEntity rack = rack(level, pos);
        for (int i = 1; i < 3; i++) {
            BlockPos bench = pos.above(2 + 2 * i);
            NetworkTests.at(player, bench, CaseType.SERVER, Registry.CARD_NE2000);
            ItemStack server = take(player, bench);
            test.assertTrue(level.getBlockState(bench).isAir(), "the tower should be gone");
            player.setItemInHand(InteractionHand.MAIN_HAND, server);
            front(player, pos, RackLayout.Kind.SERVER, i);
            test.assertTrue(player.getMainHandItem().isEmpty() && rack.server(i) != null, "not in");
            test.assertTrue(rack.server(i).parts().getStackInSlot(CaseInventory.CPU).is(Registry.CPU_386.get()), "its parts are lost");
        }
        RackServer a = rack.server(1), b = rack.server(2);
        test.assertTrue(state(a) != Coax.State.GOOD, "there is no hub yet");
        hold(player, Registry.NETWORK_HUB);
        front(player, pos, RackLayout.Kind.HUB, 0);
        rack = (ServerRackBlockEntity) level.getBlockEntity(pos);
        test.assertTrue(rack.bnc() == 6 && rack.hasRj45(4) && !rack.hasRj45(1), "sockets");

        hold(player, Registry.KVM);
        front(player, pos, RackLayout.Kind.SCREEN, 0);
        BlockPos keys = pos.north();
        level.setBlockAndUpdate(keys, Registry.KEYBOARD_PS2.get().defaultBlockState());
        ((PeripheralBlockEntity) level.getBlockEntity(keys)).connect(pos);
        test.assertTrue(keys.equals(rack.device(Port.KEYBOARD)), "no keyboard");
        front(player, pos, RackLayout.select(2));
        test.assertTrue(rack.selectedComputer() == b && b.computerId().equals(rack.computerId()), "not selected");

        player.getInventory().setItem(20, Registry.ADAPTER.toStack(2));
        hold(player, Registry.SERIAL_CABLE);
        for (int i = 1; i < 3; i++) {
            back(player, pos, RackLayout.outline(i, COM, false));
        }
        test.assertTrue(player.getMainHandItem().isEmpty()
                && new SerialPeer.End(pos, b.firstPort() + COM).equals(a.serial().cable(COM))
                && new SerialPeer.End(pos, a.firstPort() + COM).equals(b.serial().cable(COM)), "no serial cable");

        ServerRackBlockEntity all = rack;
        // Typing goes to the server that people see
        NetworkTests.ping(test, player, a, b, () -> {
            test.assertTrue(state(a) == Coax.State.GOOD && all.running() == b.running() && all.frame() != null, "the state of the rack");
            hold(player, Registry.SCREWDRIVER);
            player.setShiftKeyDown(true);
            front(player, pos, RackLayout.Kind.HUB, 0);
            player.setShiftKeyDown(false);
            test.assertTrue(all.hub().isEmpty(), "the hub is still in");
        });
    }

    /** A rack that is full works on one cord. Broken, it leaves everything. */
    @GameTest(template = "empty", timeoutTicks = 6000)
    public static void fullRackWorks(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos pos = test.absolutePos(ComputerTests.POS);
        ServerPlayer player = enter(test);
        ServerRackBlockEntity rack = rack(level, pos);
        for (int i = 0; i < 4; i++) {
            BlockPos bench = pos.above(4 + 2 * i);
            var server = TestComputer.build(level, bench, Direction.NORTH, CaseType.SERVER);
            TestComputer.put(server, 11, Registry.CARD_NE2000);
            TestComputer.put(server, CaseInventory.HARD_DISK_2, Registry.HARD_DRIVE_300MB);
            TestComputer.put(server, CaseInventory.TAPE_DRIVE, Registry.TAPE_DRIVE);
            TestComputer.put(server, CaseInventory.UPS, Registry.UPS);
            player.setItemInHand(InteractionHand.MAIN_HAND, take(player, bench));
            front(player, pos, RackLayout.Kind.SERVER, i);
        }
        hold(player, Registry.NETWORK_SWITCH);
        front(player, pos, RackLayout.Kind.HUB, 0);
        double[] most = {0};
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(rack.mains().isPresent(), "no power"))
                .thenExecute(() -> {
                    for (int i = 0; i < 4; i++) {
                        rack.server(i).togglePower(player);
                    }
                    test.assertTrue(rack.server(3).isOn(), "not on");
                })
                .thenExecuteFor(200, () -> {
                    most[0] = Math.max(most[0], rack.mains().watts());
                    test.assertTrue(rack.mains().isPresent(), "the cord cannot take it: " + most[0]);
                })
                .thenWaitUntil(() -> {
                    for (int i = 0; i < 4; i++) {
                        see(test, rack.server(i), "KB OK");
                    }
                })
                .thenExecute(() -> {
                    TactCraft.LOG.info("A full rack takes up to {} W", most[0]);
                    test.assertTrue(state(rack.server(0)) == Coax.State.GOOD, "no network");
                    CompoundTagCheck.roundTrip(test, rack);
                    level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
                    test.assertTrue(level.getBlockState(pos).isAir(), "half a rack");
                    var items = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(pos).inflate(3));
                    test.assertTrue(items.stream().filter(e -> e.getItem().is(Registry.SERVER_TOWER.asItem())
                            && e.getItem().has(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA)).count() == 4, "servers are lost");
                    test.assertTrue(items.stream().anyMatch(e -> e.getItem().is(Registry.NETWORK_SWITCH.asItem())), "the switch is lost");
                    test.assertTrue(Coax.of(level).tee(rack.node(8)) == null, "network");
                    leave(test, player);
                })
                .thenSucceed();
    }

    /** What is saved can be loaded again, and clients see what they must. */
    private static final class CompoundTagCheck {
        static void roundTrip(GameTestHelper test, ServerRackBlockEntity rack) {
            var registries = test.getLevel().registryAccess();
            ServerRackBlockEntity copy = new ServerRackBlockEntity(rack.getBlockPos(), rack.getBlockState());
            copy.loadWithComponents(rack.saveWithoutMetadata(registries), registries);
            test.assertTrue(copy.server(3).parts().getStackInSlot(CaseInventory.HARD_DISK_2).is(Registry.HARD_DRIVE_300MB.get())
                    && copy.hub().is(Registry.NETWORK_SWITCH.asItem()), "not saved");
            ServerRackBlockEntity client = new ServerRackBlockEntity(rack.getBlockPos(), rack.getBlockState());
            client.loadWithComponents(rack.getUpdateTag(registries), registries);
            test.assertTrue(client.server(2).isOn() && client.hubWorks(), "clients");
        }
    }
}
