package tactcraft.mod.test;

import static tactcraft.mod.test.ComputerTests.click;
import static tactcraft.mod.test.ComputerTests.enter;
import static tactcraft.mod.test.ComputerTests.leave;
import static tactcraft.mod.test.ComputerTests.see;
import static tactcraft.mod.test.ComputerTests.type;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.printer.PrinterBlockEntity;
import tactcraft.mod.printer.Pictures;
import tactcraft.mod.printer.PrintoutItem;
import tactcraft.mod.printer.Sticker;

@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class PrinterTests {
    /** DOS prints, a player tears the sheet off, then the cable and the card go. */
    @GameTest(template = "empty", timeoutTicks = 12_000)
    public static void dosPrintsOnPaper(GameTestHelper test) {
        BlockPos at = test.absolutePos(ComputerTests.POS), above = at.above(2);
        ServerPlayer player = enter(test);
        PcCaseBlockEntity pc = ComputerTests.build(test);
        pc.parts().setStackInSlot(9, ItemStack.EMPTY);  // without a hard disk there is nothing to install on
        pc.parts().setStackInSlot(14, ItemStack.EMPTY);
        pc.insertFloppy(player, Registry.FLOPPY_FREEDOS.toStack(), 0);
        test.getLevel().setBlockAndUpdate(above, Registry.PRINTER.get().defaultBlockState());
        PrinterBlockEntity printer = (PrinterBlockEntity) test.getLevel().getBlockEntity(above);
        TestPower.connect(test.getLevel(), above, Direction.NORTH, above);
        player.setItemInHand(InteractionHand.MAIN_HAND, Registry.PARALLEL_CABLE.toStack());
        click(player, at, Direction.SOUTH, 0.2);
        click(player, above, Direction.SOUTH, 0.2);
        test.assertTrue(printer.parallelEnd().computerPos() == null, "there is no card, so there is no port");
        TestComputer.put(pc, 11, Registry.CARD_PARALLEL);
        click(player, at, Direction.SOUTH, 0.2);
        click(player, above, Direction.SOUTH, 0.2);
        test.assertTrue(at.equals(printer.parallelEnd().computerPos()) && player.getMainHandItem().isEmpty(), "no cable");
        player.setItemInHand(InteractionHand.MAIN_HAND, Registry.PRINTER_PAPER.toStack());
        click(player, above, Direction.UP, 0.2);
        test.assertTrue(printer.sheets() == 32 && player.getMainHandItem().isEmpty(), "no paper");

        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(pc.mains().isPresent() && printer.mains().isPresent(), "no power"))
                .thenExecute(() -> pc.togglePower(player))
                .thenWaitUntil(() -> see(test, pc, "Press any key"))
                .thenExecute(() -> type(pc, 0x01, 0x81))
                .thenWaitUntil(() -> see(test, pc, "A:\\>"))
                .thenExecute(() -> type(pc, "echo hello "))  // the keyboard buffer holds fifteen keys
                .thenIdle(20)
                .thenExecute(() -> type(pc, "from dos"))
                .thenIdle(20)
                .thenExecute(() -> {
                    type(pc, 0x2A, 0x34, 0xB4, 0xAA);  // redirect
                    type(pc, "lpt1\r");
                })
                .thenIdle(200)
                .thenExecute(() -> {
                    click(player, above, Direction.UP, 0.2);
                    ItemStack paper = player.getMainHandItem();
                    test.assertTrue(paper.is(Registry.PRINTOUT.get()), "nothing printed: " + paper);
                    test.assertValueEqual(PrintoutItem.pages(paper), List.of("hello from dos"), "the sheet");
                    test.assertTrue(printer.sheets() == 31, "a sheet is used");
                    pc.parts().setStackInSlot(11, ItemStack.EMPTY);
                })
                .thenWaitUntil(() -> test.assertTrue(printer.parallelEnd().computerPos() == null, "the port is gone"))
                .thenExecute(() -> {
                    test.getLevel().setBlockAndUpdate(above, Blocks.AIR.defaultBlockState());
                    test.assertTrue(test.getLevel().getBlockState(above).isAir(), "it should stay broken");
                    leave(test, player);
                })
                .thenSucceed();
    }

    private static void send(PrinterBlockEntity printer, String text) {
        for (char c : text.toCharArray()) {
            printer.link().write(c, tactcraft.emulator.ParallelDevice.STROBE, 0);
            printer.link().write(c, 0, 0);
        }
    }

    /** One line of 32 dots, and a name. */
    private static String label(String name) { return "\u001B@\u001BA\u0008\u001Br\u0004\u001B*\u0005\u0020\u0000" + "\u0080".repeat(32) + "\r\n\n\n\n\u001B2" + name + "\f"; }

    /** Labels, a colour ribbon, a sticker on cartridges, and a picture on paper. */
    @GameTest(template = "empty", timeoutTicks = 2000)
    public static void stickersComeOutOfThePrinter(GameTestHelper test) {
        BlockPos at = test.absolutePos(ComputerTests.POS);
        ServerPlayer player = enter(test);
        test.getLevel().setBlockAndUpdate(at, Registry.PRINTER.get().defaultBlockState());
        PrinterBlockEntity printer = (PrinterBlockEntity) test.getLevel().getBlockEntity(at);
        TestPower.connect(test.getLevel(), at, Direction.NORTH, at);
        player.setItemInHand(InteractionHand.MAIN_HAND, Registry.PRINTER_PAPER.toStack());
        click(player, at, Direction.UP, 0.2);
        player.setItemInHand(InteractionHand.MAIN_HAND, Registry.PRINTER_RIBBON_COLOUR.toStack());
        click(player, at, Direction.UP, 0.2);
        test.assertTrue(printer.hasColourRibbon() && player.getMainHandItem().isEmpty(), "the ribbon is in");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Registry.LABEL_BLANK.get(), 3));
        click(player, at, Direction.UP, 0.2);
        test.assertTrue(printer.labels() == 3 && player.getMainHandItem().isEmpty(), "the labels are in");
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue((printer.link().status(0) & tactcraft.emulator.ParallelDevice.READY) != 0, "it is not ready"))
                .thenExecute(() -> send(printer, label("Snake") + label("Snake")))
                .thenWaitUntil(() -> test.assertTrue(printer.labels() == 1, "still printing"))
                .thenIdle(25)
                .thenExecute(() -> {
                    click(player, at, Direction.UP, 0.2);
                    ItemStack stickers = player.getMainHandItem();
                    test.assertTrue(stickers.is(Registry.LABEL_PRINTED.get()) && stickers.getCount() == 2, "two equal stickers: " + stickers);
                    Sticker sticker = Sticker.of(stickers);
                    test.assertValueEqual(sticker.title(), "Snake", "the name");
                    test.assertTrue(sticker.dots()[31] == 4 && sticker.dots()[32] == 0, "the yellow line");
                    for (ItemStack cartridge : List.of(Registry.CARTRIDGE_SNAKE.toStack(), Registry.POCKET_CARTRIDGE_WRITTEN.toStack())) {
                        cartridge.set(Registry.GAME.get(), new tactcraft.mod.console.WrittenGame("0".repeat(32), "X", true));
                        var input = net.minecraft.world.item.crafting.CraftingInput.of(2, 1, List.of(stickers, cartridge));
                        ItemStack made = test.getLevel().getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, input, test.getLevel())
                                .orElseThrow().value().assemble(input, test.getLevel().registryAccess());
                        test.assertTrue(made.is(cartridge.getItem()) && sticker.equals(Sticker.of(made)) && made.has(Registry.GAME.get()), "a cartridge: " + made);
                    }
                    player.getInventory().clearContent();
                    player.setItemInHand(InteractionHand.MAIN_HAND, Registry.PRINTER_PAPER.toStack());
                    click(player, at, Direction.UP, 0.2);
                    test.assertTrue(printer.sheets() == 64 && printer.labels() == 0 && player.getInventory().countItem(Registry.LABEL_BLANK.get()) == 1, "back to paper");
                    player.getInventory().clearContent();
                    send(printer, label("On paper"));
                })
                .thenWaitUntil(() -> test.assertTrue(printer.sheets() == 63, "still printing"))
                .thenIdle(25)
                .thenExecute(() -> {
                    CompoundTag saved = printer.saveWithoutMetadata(test.getLevel().registryAccess());
                    printer.loadWithComponents(saved, test.getLevel().registryAccess());
                    click(player, at, Direction.UP, 0.2);
                    ItemStack paper = player.getMainHandItem();
                    test.assertTrue(paper.is(Registry.PRINTOUT.get()) && PrintoutItem.pictures(paper).size() == 1, "a sheet with a picture: " + paper);
                    byte[] picture = tactcraft.mod.console.Cartridges.unpack(Pictures.load(test.getLevel().getServer(), PrintoutItem.pictures(paper).getFirst()));
                    test.assertTrue(picture.length == tactcraft.emulator.PrintedPage.PICTURE_SIZE && picture[15] == 0x44 && picture[16] == 0, "the picture");
                    test.assertTrue(Pictures.load(test.getLevel().getServer(), "../level").length == 0, "only pictures");
                    player.getInventory().clearContent();
                    player.setItemInHand(InteractionHand.MAIN_HAND, Registry.SCREWDRIVER.toStack());
                    click(player, at, Direction.UP, 0.2);
                    test.assertTrue(!printer.hasColourRibbon() && player.getInventory().countItem(Registry.PRINTER_RIBBON_COLOUR.get()) == 1, "the ribbon is out");
                    test.getLevel().setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
                    leave(test, player);
                })
                .thenSucceed();
    }
}
