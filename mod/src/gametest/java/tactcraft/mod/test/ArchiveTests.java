package tactcraft.mod.test;

import static tactcraft.mod.test.ComputerTests.click;
import static tactcraft.mod.test.ComputerTests.enter;
import static tactcraft.mod.test.ComputerTests.leave;
import static tactcraft.mod.test.ComputerTests.see;
import static tactcraft.mod.test.ComputerTests.type;
import static tactcraft.mod.test.PhoneTests.hold;

import java.io.IOException;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import tactcraft.archive.Library;
import tactcraft.archive.Publisher;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.archive.Archive;
import tactcraft.mod.archive.ArchiveBlockEntity;
import tactcraft.mod.archive.Publishing;
import tactcraft.mod.network.RepoAnswerPayload;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.block.RadioModemBlockEntity;
import tactcraft.mod.block.TerminalBlockEntity;
import tactcraft.mod.computer.CaseInventory;
import tactcraft.mod.telephone.ExchangeBlockEntity;
import tactcraft.mod.telephone.PhoneModemBlockEntity;

/** The ender archive at the end of a cable, of a telephone line and on the air. */
@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class ArchiveTests {
    private static final int[] ALT_R = {0x38, 0x13, 0x93, 0xB8};

    static ArchiveBlockEntity archive(ServerLevel level, BlockPos pos) {
        try {
            Archive.library().publish("SNAKE", "Eats apples", "Ivan", "XT, CGA", 1, Map.of("SNAKE.COM", new byte[700], "SNAKE.TXT", new byte[90]), "secret");
        } catch (IOException | Library.Refusal e) {
            throw new IllegalStateException(e);
        }
        level.setBlockAndUpdate(pos, Registry.ENDER_ARCHIVE.get().defaultBlockState());
        return (ArchiveBlockEntity) level.getBlockEntity(pos);
    }

    private static void cable(GameTestHelper test, ServerPlayer player, BlockPos from, BlockPos to) {
        hold(player, Registry.SERIAL_CABLE);
        click(player, from, Direction.SOUTH, 0.2);
        click(player, to, Direction.SOUTH, 0.2);
        test.assertTrue(player.getMainHandItem().isEmpty(), "no serial cable");
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void terminalReadsTheArchive(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = test.absolutePos(ComputerTests.POS), upper = at.above(2);
        ServerPlayer player = enter(test);
        ArchiveBlockEntity archive = archive(level, at);
        level.setBlockAndUpdate(upper, Registry.TERMINAL.get().defaultBlockState());
        TerminalBlockEntity terminal = (TerminalBlockEntity) level.getBlockEntity(upper);
        TestPower.connect(level, at, Direction.NORTH, at);
        TestPower.connect(level, upper, Direction.NORTH, upper);
        cable(test, player, at, upper);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(terminal.isOn() && archive.linesFrom(0) != 0, "no power"))
                .thenExecute(() -> terminal.paste("\n"))
                .thenWaitUntil(() -> test.assertTrue(ServerTests.screen(terminal).contains("ENDER ARCHIVE") && ServerTests.screen(terminal).contains("> "), "no menu"))
                .thenExecute(() -> terminal.paste("list\n"))
                .thenWaitUntil(() -> test.assertTrue(ServerTests.screen(terminal).contains("SNAKE    Eats apples"), "no list"))
                .thenExecute(() -> {
                    hold(player, Registry.SCREWDRIVER);
                    click(player, at, Direction.SOUTH, 0.2);
                    test.assertTrue(archive.cable(0) == null && terminal.cable(0) == null
                            && player.getInventory().contains(Registry.SERIAL_CABLE.toStack()), "still connected");
                    leave(test, player);
                })
                .thenSucceed();
    }

    /** With COMM and a floppy that takes files. */
    private static PcCaseBlockEntity comm(GameTestHelper test, ServerPlayer player, BlockPos at) {
        PcCaseBlockEntity pc = PhoneTests.computer(player, at, Registry.FLOPPY_COMM);
        pc.parts().setStackInSlot(CaseInventory.FIRST_FLOPPY, ComputerTests.writableSystemFloppy(test));
        return pc;
    }

    private static GameTestSequence start(GameTestHelper test, ServerPlayer player, PcCaseBlockEntity pc, String program) {
        return test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(pc.mains().isPresent(), "no power"))
                .thenExecute(() -> pc.togglePower(player))
                .thenWaitUntil(() -> see(test, pc, "Press any key"))
                .thenExecute(() -> type(pc, 0x01, 0x81))
                .thenWaitUntil(() -> see(test, pc, "A:\\>"))
                .thenExecute(() -> PhoneTests.startSecondDrive(pc, program));
    }

    private static void receive(PcCaseBlockEntity pc) { type(pc, ALT_R); }

    @GameTest(template = "empty", timeoutTicks = 12_000)
    public static void archiveAnswersTheTelephone(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = test.absolutePos(ComputerTests.POS), upper = at.above(2), top = at.above(4);
        ServerPlayer player = enter(test);
        PcCaseBlockEntity pbx = PhoneTests.computer(player, at, Registry.FLOPPY_PBX), pc = comm(test, player, upper);
        ArchiveBlockEntity archive = archive(level, top);
        ExchangeBlockEntity exchange = PhoneTests.exchange(player, at.west());
        PhoneModemBlockEntity calling = PhoneTests.modem(player, upper.west(), exchange, 0);
        PhoneModemBlockEntity answering = PhoneTests.modem(player, top.west(), exchange, 1);
        if (TestPower.exists()) {
            TestPower.unplug(level, at, Direction.NORTH, 1);
            TestPower.plugIn(level, at, Direction.NORTH, 1, exchange.getBlockPos());
            TestPower.unplug(level, upper, Direction.NORTH, 1);
            TestPower.plugIn(level, upper, Direction.NORTH, 1, calling.getBlockPos());
            TestPower.connect(level, top, Direction.NORTH, top);
            TestPower.plugIn(level, top, Direction.NORTH, 1, answering.getBlockPos());
        }
        cable(test, player, exchange.getBlockPos(), at);
        cable(test, player, calling.getBlockPos(), upper);
        cable(test, player, answering.getBlockPos(), top);
        start(test, player, pbx, "pbx")
                .thenWaitUntil(() -> test.assertTrue(pbx.serial().cable(3) != null, "cable"));
        start(test, player, pc, "comm")
                .thenWaitUntil(() -> see(test, pc, "Alt+R receive file"))
                .thenWaitUntil(() -> see(test, pbx, "The exchange is ready"))
                .thenIdle(120)  // the archive prepares its modem
                .thenExecute(() -> type(pc, "atdt102\r"))
                .thenWaitUntil(() -> see(test, pc, "ENDER ARCHIVE"))
                .thenWaitUntil(() -> see(test, pc, "BYE"))
                .thenIdle(20)
                .thenExecute(() -> type(pc, "get snake\r"))
                .thenWaitUntil(() -> see(test, pc, "Start XFER GET now"))
                .thenExecute(() -> receive(pc))
                .thenWaitUntil(() -> see(test, pc, "Where to?"))
                .thenExecute(() -> type(pc, "a:\r"))
                .thenWaitUntil(() -> see(test, pc, "Sent."))
                .thenIdle(20)
                .thenExecute(() -> type(pc, "bye\r"))
                .thenWaitUntil(() -> see(test, pc, "NO CARRIER"))
                .thenExecute(() -> {
                    test.assertTrue(archive.linesFrom(0) != 0 && !answering.hasCarrier(), "it should hang up");
                    leave(test, player);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 12_000)
    public static void archiveAnswersOnTheAir(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = test.absolutePos(ComputerTests.POS), upper = at.above(2);
        ServerPlayer player = enter(test);
        PcCaseBlockEntity pc = comm(test, player, at);
        ArchiveBlockEntity archive = archive(level, upper);
        for (BlockPos host : new BlockPos[] {at, upper}) {
            BlockPos box = host.west(), antenna = host.west(2);
            level.setBlockAndUpdate(box, Registry.RADIO_MODEM.get().defaultBlockState());
            level.setBlockAndUpdate(antenna, Registry.ANTENNA_WHIP.get().defaultBlockState());
            if (TestPower.exists()) {
                if (host.equals(at)) {
                    TestPower.unplug(level, at, Direction.NORTH, 1);
                } else {
                    TestPower.connect(level, upper, Direction.NORTH, upper);
                }
                TestPower.plugIn(level, host, Direction.NORTH, 1, box);
            }
            cable(test, player, box, host);
            hold(player, Registry.COAX_CABLE);
            click(player, antenna, Direction.UP, 0.2);
            click(player, box, Direction.UP, 0.2);
        }
        BlockPos far = upper.west();
        start(test, player, pc, "comm")
                .thenWaitUntil(() -> see(test, pc, "Alt+R receive file"))
                .thenExecute(() -> type(pc, "mycall ivan\r"))
                .thenWaitUntil(() -> see(test, pc, "OK"))
                .thenExecute(() -> type(pc, "converse\r"))
                .thenWaitUntil(() -> see(test, pc, "goes on the air"))
                .thenIdle(120)
                .thenExecute(() -> {
                    test.assertTrue(((RadioModemBlockEntity) level.getBlockEntity(far)).cable(0) != null && archive.cable(0) != null, "cables");
                    type(pc, "archive list\r");
                })
                .thenWaitUntil(() -> see(test, pc, "ARCHIV>IVAN:SNAKE    Eats apples"))
                .thenExecute(() -> type(pc, "archive get"))
                .thenIdle(20)
                .thenExecute(() -> type(pc, " snake\r"))
                .thenWaitUntil(() -> see(test, pc, "Start XFER GET now"))
                .thenExecute(() -> receive(pc))
                .thenWaitUntil(() -> see(test, pc, "Where to?"))
                .thenExecute(() -> type(pc, "a:\r"))
                .thenWaitUntil(() -> see(test, pc, "Done."))
                .thenExecute(() -> leave(test, player))
                .thenSucceed();
    }

    /** FTP through a hub, with two cables at the archive. */
    @GameTest(template = "empty", timeoutTicks = 12_000)
    public static void archiveIsOnTheNetwork(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = test.absolutePos(ComputerTests.POS), upper = at.above(2), hub = at.above(4);
        ServerPlayer player = enter(test);
        PcCaseBlockEntity pc = NetworkTests.at(player, at, tactcraft.mod.computer.CaseType.AT, Registry.CARD_NE2000);
        ArchiveBlockEntity archive = archive(level, upper);
        NetworkTests.hub(player, hub);
        for (BlockPos each : new BlockPos[] {upper, hub}) {
            TestPower.connect(level, each, Direction.NORTH, each);
        }
        hold(player, Registry.NETWORK_UTP_CABLE);
        ComputerTests.clickPort(player, at, 4);
        NetworkTests.socket(player, hub, 0);
        test.assertTrue(player.getMainHandItem().isEmpty(), "the computer");
        hold(player, Registry.NETWORK_UTP_CABLE);
        click(player, upper, Direction.SOUTH, 4, 7);
        NetworkTests.socket(player, hub, 1);
        test.assertTrue(player.getMainHandItem().isEmpty(), "the archive");
        PhoneTests.emptyHand(player);
        start(test, player, pc, "")
                .thenExecute(() -> type(pc, "net 1\r"))
                .thenWaitUntil(() -> see(test, pc, "FTPSRV_PASSWORD"))
                .thenIdle(20)
                .thenExecute(() -> type(pc, "ftp 192."))  // the keyboard buffer has room for 15
                .thenWaitUntil(() -> see(test, pc, ">ftp 192."))
                .thenExecute(() -> type(pc, "168.1.250\r"))
                .thenWaitUntil(() -> see(test, pc, "Userid"))
                .thenExecute(() -> type(pc, "guest\r"))
                .thenWaitUntil(() -> see(test, pc, "Password"))
                .thenExecute(() -> type(pc, "guest\r"))
                .thenWaitUntil(() -> see(test, pc, "logged in"))
                .thenIdle(20)
                .thenExecute(() -> type(pc, "cd snake\r"))
                .thenWaitUntil(() -> see(test, pc, "You are in /SNAKE"))
                .thenIdle(20)
                .thenExecute(() -> type(pc, "get snake.com\r"))
                .thenWaitUntil(() -> see(test, pc, "700 bytes"))
                .thenExecute(() -> {
                    hold(player, Registry.SCREWDRIVER);
                    click(player, upper, Direction.SOUTH, 4, 7);
                    test.assertTrue(player.getInventory().contains(Registry.NETWORK_UTP_CABLE.toStack()), "the screwdriver");
                    leave(test, player);
                })
                .thenSucceed();
    }

    /** REPO asks one player at a time and believes nobody else. */
    @GameTest(template = "empty")
    public static void onlyThePlayerAnswersForGitHub(GameTestHelper test) {
        ServerPlayer player = enter(test), other = enter(test);
        var asked = Publishing.INSTANCE.ask(player, new Publisher.Commit("Ivan/snake", "0".repeat(40), "x", Map.of("A.COM", new byte[500_000]), java.util.List.of()));
        test.assertTrue(Publishing.INSTANCE.ask(player, new Publisher.Login()).isCompletedExceptionally(), "two questions");
        for (int id = 0; id < 1000; id++) {
            Publishing.INSTANCE.answer(other, new RepoAnswerPayload(id, true, "me"));
        }
        test.assertFalse(asked.isDone(), "the wrong player");
        for (int id = 0; id < 1000; id++) {
            Publishing.INSTANCE.answer(player, new RepoAnswerPayload(id, true, "good\u0007"));
        }
        test.assertTrue("good?".equals(asked.getNow("")), "no answer");
        var again = Publishing.INSTANCE.ask(player, new Publisher.Login());
        again.cancel(true);
        test.assertFalse(Publishing.INSTANCE.ask(player, new Publisher.Logout()).isDone(), "it still waits for the first");
        test.assertTrue(Publishing.INSTANCE.ask("Nobody_here", new Publisher.Login()).isCompletedExceptionally(), "nobody");
        leave(test, player);
        leave(test, other);
        test.succeed();
    }
}
