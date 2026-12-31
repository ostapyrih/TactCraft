package tactcraft.mod.test;

import static tactcraft.mod.test.ComputerTests.clickPort;
import static tactcraft.mod.test.ComputerTests.enter;
import static tactcraft.mod.test.ComputerTests.leave;
import static tactcraft.mod.test.ComputerTests.see;
import static tactcraft.mod.test.ComputerTests.type;
import static tactcraft.mod.test.PhoneTests.emptyHand;
import static tactcraft.mod.test.PhoneTests.hold;

import java.io.IOException;
import java.io.UncheckedIOException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.DeferredItem;
import tactcraft.emulator.Disk;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.computer.CaseInventory;
import tactcraft.mod.computer.CaseType;
import tactcraft.mod.computer.ComputerManager;
import tactcraft.mod.computer.DiskStore;
import tactcraft.mod.ethernet.Coax;
import tactcraft.mod.ethernet.Coax.State;
import tactcraft.mod.ethernet.HubBlock;
import tactcraft.mod.ethernet.HubBlockEntity;
import tactcraft.mod.ethernet.TwistedPairs;

@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class NetworkTests {
    /** The bracket of slot 11. */
    private static final int PORT = 4;

    private static void put(ServerPlayer player, DeferredItem<? extends Item> item, BlockPos pos, int port) {
        hold(player, item);
        clickPort(player, pos, port);
    }

    /** A copy of the Network floppy: these computers have no hard disk, and the original cannot keep their settings. */
    static ItemStack copy() {
        ItemStack stack = Registry.FLOPPY_BLANK.toStack();
        DiskStore.identify(stack);
        DiskStore disks = ComputerManager.get().disks();
        try {
            Disk from = disks.open(Registry.FLOPPY_NET.toStack()), to = disks.open(stack);
            byte[] sector = new byte[512];
            for (int i = 0; i < 720; i++) {
                from.read(i, sector);
                to.write(i, sector);
            }
            DiskStore.close(to);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return stack;
    }

    private static void cable(ServerPlayer player, BlockPos from, BlockPos to) {
        hold(player, Registry.NETWORK_COAX_CABLE);
        clickPort(player, from, PORT);
        clickPort(player, to, PORT);
    }

    private static State state(PcCaseBlockEntity computer) { return computer.network().state(PORT); }

    /** T-pieces, cables and terminators go on and come off, and the line knows what it lacks. */
    @GameTest(template = "empty")
    public static void coaxNeedsTwoEnds(GameTestHelper test) {
        BlockPos at = test.absolutePos(ComputerTests.POS);
        ServerPlayer player = enter(test);
        BlockPos[] pos = {at, at.above(), at.above(2)};
        PcCaseBlockEntity[] pc = new PcCaseBlockEntity[3];
        for (int i = 0; i < 3; i++) {
            test.getLevel().setBlockAndUpdate(pos[i], Registry.PC_CASE_XT.get().defaultBlockState());
            pc[i] = (PcCaseBlockEntity) test.getLevel().getBlockEntity(pos[i]);
            TestComputer.put(pc[i], 0, Registry.MOTHERBOARD_XT);
            put(player, Registry.BNC_TEE, pos[i], PORT);
            test.assertFalse(player.getMainHandItem().isEmpty(), "there is no card yet");
            TestComputer.put(pc[i], 11, Registry.CARD_NE1000);
            put(player, Registry.BNC_TERMINATOR, pos[i], PORT);
            test.assertFalse(player.getMainHandItem().isEmpty(), "there is no T-piece yet");
            put(player, Registry.BNC_TEE, pos[i], PORT);
            test.assertTrue(player.getMainHandItem().isEmpty() && state(pc[i]) == State.OPEN, "the T-piece should be on");
        }
        cable(player, pos[0], pos[1]);
        cable(player, pos[1], pos[2]);
        test.assertTrue(player.getMainHandItem().isEmpty() && state(pc[0]) == State.OPEN, "terminators are missing");
        put(player, Registry.BNC_TERMINATOR, pos[0], PORT);
        test.assertTrue(state(pc[2]) == State.OPEN, "one is missing");
        put(player, Registry.BNC_TERMINATOR, pos[1], PORT);
        test.assertFalse(player.getMainHandItem().isEmpty(), "both sides are taken");
        put(player, Registry.BNC_TERMINATOR, pos[2], PORT);
        test.assertTrue(state(pc[1]) == State.GOOD, "the line should work");

        Coax coax = Coax.of(test.getLevel());
        Coax.Line line = coax.line(pc[1].network().node(PORT));
        test.assertTrue(line.nodes().size() == 3 && line.length() == 2, "three computers and two blocks");
        CompoundTag client = pc[1].getUpdateTag(test.getLevel().registryAccess());
        test.assertTrue(client.getList("network", 10).getCompound(0).getByte("state") == State.GOOD.ordinal(), "clients should know");
        CompoundTag saved = coax.save(new CompoundTag(), (HolderLookup.Provider) test.getLevel().registryAccess());
        test.assertTrue(saved.getList("tees", 10).size() >= 3, "not saved");

        // The screwdriver takes the later things first
        put(player, Registry.SCREWDRIVER, pos[2], PORT);
        test.assertTrue(player.getInventory().countItem(Registry.BNC_TERMINATOR.get()) == 1 && state(pc[0]) == State.OPEN, "a terminator");
        cable(player, pos[2], pos[2]);
        test.assertFalse(player.getMainHandItem().isEmpty(), "no cable from a T-piece to itself");
        put(player, Registry.SCREWDRIVER, pos[0], PORT);
        test.assertTrue(coax.freeSide(pc[0].network().node(PORT)) == 1, "the terminator of the first");
        cable(player, pos[0], pos[2]);
        test.assertTrue(state(pc[1]) == State.LOOP, "a ring");
        emptyHand(player);

        // A card that is pulled out leaves its T-piece and cables
        pc[0].parts().setStackInSlot(11, ItemStack.EMPTY);
        test.startSequence()
                .thenWaitUntil(() -> {
                    test.assertTrue(coax.tee(pc[0].network().node(PORT)) == null && state(pc[1]) == State.OPEN, "still on the line");
                    test.assertItemEntityPresent(Registry.BNC_TEE.get());
                })
                .thenExecute(() -> {
                    test.getLevel().setBlockAndUpdate(pos[1], Blocks.AIR.defaultBlockState());
                    test.assertTrue(coax.tee(new Coax.Node(pos[1], PORT)) == null, "the case is gone");
                    test.assertTrue(coax.line(pc[2].network().node(PORT)).nodes().size() == 1, "only one is left");
                    test.getLevel().setBlockAndUpdate(pos[2], Blocks.AIR.defaultBlockState());
                    leave(test, player);
                })
                .thenSucceed();
    }

    /** One computer shares its files, the other asks it for an answer, until somebody takes off a terminator. */
    @GameTest(template = "empty", timeoutTicks = 12_000)
    public static void computersReachEachOther(GameTestHelper test) {
        BlockPos posA = test.absolutePos(ComputerTests.POS), posB = posA.above(2);
        ServerPlayer player = enter(test);
        PcCaseBlockEntity a = PhoneTests.computer(player, posA, Registry.FLOPPY_NET), b = PhoneTests.computer(player, posB, Registry.FLOPPY_NET);
        for (PcCaseBlockEntity pc : new PcCaseBlockEntity[] {a, b}) {
            pc.parts().setStackInSlot(CaseInventory.FIRST_FLOPPY + 1, copy());
            TestComputer.put(pc, 11, Registry.CARD_NE1000);
            put(player, Registry.BNC_TEE, pc.getBlockPos(), PORT);
            put(player, Registry.BNC_TERMINATOR, pc.getBlockPos(), PORT);
        }
        cable(player, posA, posB);
        test.assertTrue(state(a) == State.GOOD, "the line should work");
        ping(test, player, a, b, () -> {
            put(player, Registry.SCREWDRIVER, posA, PORT);  // the cable: it went on last
            put(player, Registry.SCREWDRIVER, posA, PORT);
            test.assertTrue(state(b) == State.OPEN, "the line should be open");
        });
    }

    /** Starts the network on both and pings the first from the second, then once more after the network is broken. */
    static void ping(GameTestHelper test, ServerPlayer player, PcCaseBlockEntity a, PcCaseBlockEntity b, Runnable breakIt) {
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(a.mains().isPresent() && b.mains().isPresent(), "no power"))
                .thenExecute(() -> {
                    a.togglePower(player);
                    b.togglePower(player);
                })
                .thenWaitUntil(() -> {
                    see(test, a, "Press any key");
                    see(test, b, "Press any key");
                })
                .thenExecute(() -> {
                    type(a, 0x01, 0x81);
                    type(b, 0x01, 0x81);
                })
                .thenWaitUntil(() -> {
                    see(test, a, "A:\\>");
                    see(test, b, "A:\\>");
                })
                .thenExecute(() -> {
                    PhoneTests.startSecondDrive(a, "");
                    PhoneTests.startSecondDrive(b, "");
                    type(a, "net 1\r");
                    type(b, "net 2\r");
                })
                .thenWaitUntil(() -> {
                    see(test, a, "192.168.1.1");
                    see(test, b, "192.168.1.2");
                    see(test, a, "FTPSRV_PASSWORD");
                    see(test, b, "FTPSRV_PASSWORD");
                })
                .thenIdle(20)
                .thenExecute(() -> type(a, "share\r"))
                .thenWaitUntil(() -> see(test, a, "end the server"))
                .thenExecute(() -> type(b, "ping "))  // the keyboard buffer has room for 15
                .thenWaitUntil(() -> see(test, b, ">ping"))
                .thenExecute(() -> type(b, "192.168.1.1\r"))
                .thenWaitUntil(() -> see(test, b, "Replies received: 4"))
                .thenExecute(breakIt)
                .thenIdle(20)
                .thenExecute(() -> type(b, "cls\r"))
                .thenWaitUntil(() -> test.assertFalse(TestComputer.text(b).contains("Replies"), "the screen should be clear"))
                .thenExecute(() -> type(b, "ping "))
                .thenWaitUntil(() -> see(test, b, ">ping"))
                .thenExecute(() -> type(b, "192.168.1.1\r"))
                .thenWaitUntil(() -> test.assertTrue(TestComputer.text(b).contains("Replies received: 0")
                        || TestComputer.text(b).contains("ARP"), "it should fail"))
                .thenExecute(() -> leave(test, player))
                .thenSucceed();
    }

    static PcCaseBlockEntity at(ServerPlayer player, BlockPos pos, CaseType type, DeferredItem<? extends Item> card) {
        PcCaseBlockEntity pc = TestComputer.build(player.level(), pos, Direction.NORTH, type);
        pc.parts().setStackInSlot(CaseInventory.HARD_DISK, ItemStack.EMPTY);
        pc.parts().setStackInSlot(CaseInventory.FIRST_DRIVE + 1, ItemStack.EMPTY);
        TestComputer.put(pc, CaseInventory.FIRST_DRIVE + 1, Registry.FLOPPY_DRIVE_360K);
        TestComputer.put(pc, 11, card);
        pc.insertFloppy(player, Registry.FLOPPY_FREEDOS.toStack(), 0);
        pc.parts().setStackInSlot(CaseInventory.FIRST_FLOPPY + 1, copy());
        return pc;
    }

    static HubBlockEntity hub(ServerPlayer player, BlockPos pos) {
        player.level().setBlockAndUpdate(pos, Registry.NETWORK_HUB.get().defaultBlockState());
        return (HubBlockEntity) player.level().getBlockEntity(pos);
    }

    static void socket(ServerPlayer player, BlockPos hub, int port) {
        Vec3 at = HubBlock.socket(player.level().getBlockState(hub), port);
        Direction side = HubBlock.out(player.level().getBlockState(hub), port);
        PhoneTests.clickAt(player, hub, side, at);
    }

    /** Twisted pair goes only through hubs, which also repeat onto a coaxial line, and never in a ring. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void hubsJoinCables(GameTestHelper test) {
        BlockPos at = test.absolutePos(ComputerTests.POS), first = at.west(), second = first.above(2);
        ServerPlayer player = enter(test);
        PcCaseBlockEntity old = (PcCaseBlockEntity) place(player, at, Registry.PC_CASE_XT, Registry.MOTHERBOARD_XT, Registry.CARD_NE1000);
        PcCaseBlockEntity a = (PcCaseBlockEntity) place(player, at.above(), Registry.PC_CASE_AT, Registry.MOTHERBOARD_286, Registry.CARD_NE2000);
        PcCaseBlockEntity b = (PcCaseBlockEntity) place(player, at.above(2), Registry.PC_CASE_AT, Registry.MOTHERBOARD_286, Registry.CARD_NE2000);
        hub(player, first);
        hub(player, second);
        TwistedPairs pairs = TwistedPairs.of(test.getLevel());

        hold(player, Registry.NETWORK_UTP_CABLE);
        clickPort(player, at, PORT);
        test.assertTrue(tactcraft.mod.block.Cables.heldPos(player) == null, "an NE1000 has no such socket");
        clickPort(player, a.getBlockPos(), PORT);
        clickPort(player, b.getBlockPos(), PORT);
        test.assertFalse(player.getMainHandItem().isEmpty(), "two cards need a hub");
        socket(player, first, 5);
        test.assertTrue(player.getMainHandItem().isEmpty() && new Coax.Node(first, 5).equals(pairs.other(a.network().node(PORT))), "the last socket");
        hold(player, Registry.NETWORK_UTP_CABLE);
        clickPort(player, b.getBlockPos(), PORT);
        socket(player, second, 0);
        hold(player, Registry.NETWORK_UTP_CABLE);
        socket(player, first, 1);
        socket(player, second, 1);
        test.assertTrue(player.getMainHandItem().isEmpty(), "hubs can be joined");
        // The XT hangs on the coaxial socket of the first hub
        put(player, Registry.BNC_TEE, at, PORT);
        put(player, Registry.BNC_TERMINATOR, at, PORT);
        for (var part : java.util.List.of(Registry.BNC_TEE, Registry.BNC_TERMINATOR)) {
            hold(player, part);
            socket(player, first, HubBlock.Kind.HUB.sockets);
            test.assertTrue(player.getMainHandItem().isEmpty(), "should go onto the hub");
        }
        hold(player, Registry.NETWORK_COAX_CABLE);
        clickPort(player, at, PORT);
        socket(player, first, HubBlock.Kind.HUB.sockets);
        test.assertTrue(player.getMainHandItem().isEmpty(), "the coaxial cable");
        if (TestPower.exists()) {
            test.assertTrue(state(a) == State.HUB_OFF, "no power yet");
        }
        TestPower.connect(test.getLevel(), first, Direction.NORTH, first);
        TestPower.connect(test.getLevel(), second, Direction.NORTH, second);
        test.startSequence()
                .thenWaitUntil(() -> {
                    for (PcCaseBlockEntity pc : new PcCaseBlockEntity[] {old, a, b}) {
                        test.assertTrue(state(pc) == State.GOOD, "not yet");
                        test.assertTrue(pairs.domain(pc.network().node(PORT)).cards().size() == 3, "all three hear each other");
                    }
                })
                .thenExecute(() -> {
                    CompoundTag saved = pairs.save(new CompoundTag(), (HolderLookup.Provider) test.getLevel().registryAccess());
                    test.assertTrue(saved.getList("cables", 10).size() >= 3 && saved.getLongArray("hubs_on").length >= 2, "not saved");
                    hold(player, Registry.NETWORK_UTP_CABLE);
                    socket(player, first, 2);
                    socket(player, second, 2);
                    test.assertTrue(state(a) == State.HUB_LOOP && state(old) == State.HUB_LOOP, "a ring");
                    put(player, Registry.SCREWDRIVER, a.getBlockPos(), PORT);
                    test.assertTrue(state(a) == State.NO_TEE && player.getInventory().countItem(Registry.NETWORK_UTP_CABLE.get()) == 1, "taken out");
                    hold(player, Registry.SCREWDRIVER);
                    socket(player, second, 2);
                    test.assertTrue(state(b) == State.GOOD, "no ring any more");
                    test.getLevel().setBlockAndUpdate(second, Blocks.AIR.defaultBlockState());
                    test.assertTrue(state(b) == State.NO_TEE && state(old) == State.GOOD, "one hub is gone");
                    test.assertTrue(pairs.domain(old.network().node(PORT)).cards().size() == 1, "alone");
                    test.assertItemEntityPresent(Registry.NETWORK_UTP_CABLE.get());
                    test.getLevel().setBlockAndUpdate(first, Blocks.AIR.defaultBlockState());
                    for (int i = 0; i < 3; i++) {
                        test.getLevel().setBlockAndUpdate(at.above(i), Blocks.AIR.defaultBlockState());
                    }
                    leave(test, player);
                })
                .thenSucceed();
    }

    private static net.minecraft.world.level.block.entity.BlockEntity place(ServerPlayer player, BlockPos pos,
            net.neoforged.neoforge.registries.DeferredBlock<?> pcCase, DeferredItem<? extends Item> board, DeferredItem<? extends Item> card) {
        player.level().setBlockAndUpdate(pos, pcCase.get().defaultBlockState());
        PcCaseBlockEntity pc = (PcCaseBlockEntity) player.level().getBlockEntity(pos);
        TestComputer.put(pc, 0, board);
        TestComputer.put(pc, 11, card);
        return pc;
    }

    /** A 286 and a 386 on a hub. */
    @GameTest(template = "empty", timeoutTicks = 12_000)
    public static void computersReachEachOtherThroughAHub(GameTestHelper test) {
        BlockPos posA = test.absolutePos(ComputerTests.POS), posB = posA.above(2), box = posA.above(4);
        ServerPlayer player = enter(test);
        PcCaseBlockEntity a = at(player, posA, CaseType.AT, Registry.CARD_NE2000), b = at(player, posB, CaseType.TOWER, Registry.CARD_NE2000);
        hub(player, box);
        test.assertTrue(a.network().text(PORT, a.network().state(PORT)).equals(
                net.minecraft.network.chat.Component.translatable("message.tactcraft.network_no_cable")), "a card for twisted pair needs no T-piece");
        TestPower.connect(test.getLevel(), box, Direction.NORTH, box);
        for (int i = 0; i < 2; i++) {
            hold(player, Registry.NETWORK_UTP_CABLE);
            clickPort(player, i == 0 ? posA : posB, PORT);
            socket(player, box, i);
            test.assertTrue(player.getMainHandItem().isEmpty(), "the cable should be in");
        }
        ping(test, player, a, b, () -> put(player, Registry.SCREWDRIVER, posA, PORT));
    }

    /** The same without a cable. */
    @GameTest(template = "empty", timeoutTicks = 12_000)
    public static void computersReachEachOtherByRadio(GameTestHelper test) {
        BlockPos posA = test.absolutePos(ComputerTests.POS), posB = posA.above(2);
        ServerPlayer player = enter(test);
        PcCaseBlockEntity a = at(player, posA, CaseType.AT, Registry.CARD_WAVELAN), b = at(player, posB, CaseType.AT, Registry.CARD_WAVELAN);
        // Blocks that were just placed are known a tick later.
        test.runAfterDelay(5, () -> {
            BlockPos antenna = posA.above(4);
            test.getLevel().setBlockAndUpdate(antenna, Registry.CELL_ANTENNA_OMNI.get().defaultBlockState());
            hold(player, Registry.COAX_CABLE);
            clickPort(player, posA, PORT);
            ComputerTests.click(player, antenna, Direction.NORTH, 0.5);
            test.assertTrue(player.getMainHandItem().isEmpty() && antenna.equals(a.network().antenna(PORT)), "no antenna");
            hold(player, Registry.COAX_CABLE);
            clickPort(player, posB, PORT);
            ComputerTests.click(player, antenna, Direction.NORTH, 0.5);
            test.assertTrue(b.network().antenna(PORT) == null, "one antenna for two computers");
            put(player, Registry.SCREWDRIVER, posA, PORT);
            test.assertTrue(a.network().antenna(PORT) == null, "the cable should be off");
            a.connectAntenna(PORT, antenna);
            ping(test, player, a, b, () -> a.togglePower(player));
        });
    }
}
