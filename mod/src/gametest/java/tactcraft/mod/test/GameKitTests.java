package tactcraft.mod.test;

import static tactcraft.mod.test.ComputerTests.click;
import static tactcraft.mod.test.ComputerTests.see;
import static tactcraft.mod.test.ComputerTests.type;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import tactcraft.emulator.ChipLink;
import tactcraft.emulator.ParallelDevice;
import tactcraft.mod.Config;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.console.Cartridges;
import tactcraft.mod.console.ConsoleBlockEntity;
import tactcraft.mod.console.EraserBlockEntity;
import tactcraft.mod.console.ProgrammerBlockEntity;
import tactcraft.mod.console.WrittenGame;

/** Games of players: from the computer to a chip, into a cartridge, into the console. */
@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class GameKitTests {
    private static final BlockPos MIDDLE = new BlockPos(2, 2, 2);

    /** What BURN and TRY do, without a computer. */
    private static int send(ParallelDevice link, String name, byte[] file) {
        put(link, 'T', 'C', 'W', file.length & 255, file.length >> 8 & 255, file.length >> 16, 0);
        for (int i = 0; i < 8; i++) {
            put(link, i < name.length() ? name.charAt(i) : ' ');
        }
        int sum = 0;
        for (byte b : file) {
            put(link, b & 255);
            sum += b & 255;
        }
        put(link, sum & 255, sum >> 8 & 255);
        return link.status(0) >> 4 & 15;
    }

    private static void put(ParallelDevice link, int... bytes) {
        for (int b : bytes) {
            link.write(b, ParallelDevice.INIT | ParallelDevice.STROBE, 0);
            link.write(b, ParallelDevice.INIT, 0);
        }
    }

    private static ItemStack craft(Level level, ItemStack... stacks) {
        CraftingInput input = CraftingInput.of(stacks.length, 1, List.of(stacks));
        return level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).map(r -> r.value().assemble(input, level.registryAccess())).orElse(ItemStack.EMPTY);
    }

    private static byte[] snake(GameTestHelper test) {
        try {
            return GameKitTests.class.getResourceAsStream("/tactcraft/cartridge/snake.nes").readAllBytes();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 800)
    public static void hoppersFeedTheProgrammer(GameTestHelper test) {
        ServerPlayer player = ComputerTests.enter(test);
        BlockPos at = test.absolutePos(MIDDLE), above = at.above(), below = at.below();
        Level level = test.getLevel();
        level.setBlockAndUpdate(at, Registry.CHIP_PROGRAMMER.get().defaultBlockState());
        level.setBlockAndUpdate(above, Blocks.HOPPER.defaultBlockState());
        level.setBlockAndUpdate(below, Blocks.HOPPER.defaultBlockState());
        TestPower.connect(level, at, Direction.NORTH, at);
        ProgrammerBlockEntity programmer = (ProgrammerBlockEntity) level.getBlockEntity(at);
        HopperBlockEntity from = (HopperBlockEntity) level.getBlockEntity(above), to = (HopperBlockEntity) level.getBlockEntity(below);
        from.setItem(0, Registry.EPROM_BLANK.toStack(2));
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(programmer.mains().isPresent(), "no power"))
                .thenIdle(3)
                .thenExecute(() -> {
                    test.assertValueEqual(send(programmer.link(), "MYGAME", new byte[100]), ChipLink.REFUSED, "no game");
                    Config.CARTRIDGE_WRITING.set(false);
                    test.assertValueEqual(send(programmer.link(), "MYGAME", snake(test)), ChipLink.FORBIDDEN, "the owner says no");
                    Config.CARTRIDGE_WRITING.set(true);
                    test.assertValueEqual(send(programmer.link(), "MYGAME", snake(test)), ChipLink.OK, "a game");
                    put(programmer.link(), 'T', 'C', 'B', 3);
                })
                .thenWaitUntil(() -> test.assertTrue(to.getItem(0).getCount() == 2, "two written chips should fall out below"))
                .thenExecute(() -> {
                    WrittenGame game = WrittenGame.of(to.getItem(0));
                    test.assertValueEqual(game.title(), "MYGAME", "the title");
                    player.setItemInHand(InteractionHand.MAIN_HAND, Registry.EPROM_BLANK.toStack(5));
                    click(player, at, Direction.UP, 0.1);
                    test.assertTrue(player.getMainHandItem().isEmpty(), "chips by hand");
                })
                .thenWaitUntil(() -> test.assertTrue(to.getItem(0).getCount() == 3, "the third"))
                .thenIdle(110)
                .thenExecute(() -> {
                    test.assertTrue(to.getItem(0).getCount() == 3, "not more than ordered");
                    ItemStack chip = to.getItem(0).copyWithCount(1), blank = Registry.CARTRIDGE_BLANK.toStack();
                    ItemStack cartridge = craft(level, blank, chip);
                    test.assertTrue(cartridge.is(Registry.CARTRIDGE_WRITTEN.get()) && WrittenGame.of(cartridge).equals(WrittenGame.of(chip)), "a cartridge: " + cartridge);
                    test.assertTrue(ItemStack.isSameItemSameComponents(craft(level, cartridge), chip), "and apart again");
                    test.assertTrue(craft(level, blank, chip, chip.copy()).isEmpty(), "one chip only");
                    level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
                    ComputerTests.leave(test, player);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 800)
    public static void lightErasesChips(GameTestHelper test) {
        ServerPlayer player = ComputerTests.enter(test);
        BlockPos at = test.absolutePos(MIDDLE);
        Level level = test.getLevel();
        level.setBlockAndUpdate(at, Registry.ERASER.get().defaultBlockState());
        TestPower.connect(level, at, Direction.NORTH, at);
        EraserBlockEntity eraser = (EraserBlockEntity) level.getBlockEntity(at);
        ItemStack chips = Registry.EPROM_WRITTEN.toStack(20);
        chips.set(Registry.GAME.get(), new WrittenGame("0".repeat(32), "OLD", false));
        player.setItemInHand(InteractionHand.MAIN_HAND, chips);
        click(player, at, Direction.UP, 0.1);
        test.assertTrue(player.getMainHandItem().getCount() == 4, "sixteen fit");
        player.getInventory().clearContent();
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(eraser.mains().isPresent(), "no power"))
                .thenExecute(() -> click(player, at, Direction.UP, 0.1))
                .thenIdle(410)
                .thenExecute(() -> {
                    click(player, at, Direction.UP, 0.1);
                    test.assertTrue(player.getInventory().countItem(Registry.EPROM_BLANK.get()) == 16, "sixteen blank chips");
                    ComputerTests.leave(test, player);
                })
                .thenSucceed();
    }

    /** An item from a creative client must not open other files of the server. */
    @GameTest(template = "empty")
    public static void forgedChipsLeadNowhere(GameTestHelper test) {
        for (String id : List.of("../../level.dat", "..", "", "/etc/passwd", "0".repeat(32))) {
            try {
                Cartridges.load(test.getLevel().getServer(), Cartridges.WRITTEN + id);
                test.fail("opened " + id);
            } catch (java.io.IOException e) {
                // as it should be
            }
        }
        test.succeed();
    }

    /** The whole way: DOS, the floppy of the kit, TRY, the cable, the console. */
    @GameTest(template = "empty", timeoutTicks = 12_000)
    public static void computerSendsAGameToTheConsole(GameTestHelper test) {
        BlockPos at = test.absolutePos(ComputerTests.POS), above = at.above(2);
        ServerPlayer player = ComputerTests.enter(test);
        PcCaseBlockEntity pc = ComputerTests.build(test);
        pc.parts().setStackInSlot(9, ItemStack.EMPTY);
        pc.parts().setStackInSlot(14, ItemStack.EMPTY);
        TestComputer.put(pc, 11, Registry.CARD_PARALLEL);
        pc.insertFloppy(player, Registry.FLOPPY_FREEDOS.toStack(), 0);
        test.getLevel().setBlockAndUpdate(above, Registry.CONSOLE.get().defaultBlockState());
        ConsoleBlockEntity console = (ConsoleBlockEntity) test.getLevel().getBlockEntity(above);
        TestPower.connect(test.getLevel(), above, Direction.NORTH, above);
        player.setItemInHand(InteractionHand.MAIN_HAND, Registry.CARTRIDGE_DEV.toStack());
        click(player, above, Direction.UP, 0.2);
        test.assertTrue(player.getMainHandItem().isEmpty(), "an empty developer cartridge goes in");
        player.setItemInHand(InteractionHand.MAIN_HAND, Registry.PARALLEL_CABLE.toStack());
        click(player, at, Direction.SOUTH, 0.2);
        click(player, above, Direction.SOUTH, 0.2);
        test.assertTrue(at.equals(console.parallelEnd().computerPos()) && player.getMainHandItem().isEmpty(), "no cable");
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(pc.mains().isPresent() && console.mains().isPresent(), "no power"))
                .thenExecute(() -> {
                    pc.togglePower(player);
                    console.togglePower();
                })
                .thenWaitUntil(() -> see(test, pc, "Press any key"))
                .thenExecute(() -> type(pc, 0x01, 0x81))
                .thenWaitUntil(() -> see(test, pc, "A:\\>"))
                .thenExecute(() -> {
                    test.assertTrue(console.gameTicks() < 0, "there is no game yet");
                    pc.parts().setStackInSlot(tactcraft.mod.computer.CaseInventory.FIRST_FLOPPY, Registry.FLOPPY_GAMEDEV.toStack());
                })
                .thenIdle(20)
                .thenExecute(() -> type(pc, "try snake\r"))
                .thenWaitUntil(() -> see(test, pc, "on the cartridge"))
                .thenWaitUntil(() -> test.assertTrue(console.gameTicks() >= 0, "the game begins"))
                .thenExecute(() -> {
                    test.getLevel().setBlockAndUpdate(above, Blocks.AIR.defaultBlockState());
                    ComputerTests.leave(test, player);
                })
                .thenSucceed();
    }
}
