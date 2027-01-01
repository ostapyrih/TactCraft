package tactcraft.mod.test;

import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkChannel;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;
import tactcraft.console.PocketKhlop;
import tactcraft.console.PocketRom;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.console.Cartridges;
import tactcraft.mod.network.PocketPayloads;
import tactcraft.mod.network.PocketPayloads.Action;
import tactcraft.mod.network.PocketPayloads.Mode;
import tactcraft.mod.network.PocketPayloads.Reason;
import tactcraft.mod.pocket.PocketItem;
import tactcraft.mod.pocket.Pockets;

/** The pocket console, its cartridges and the cable for two. */
@GameTestHolder(TactCraft.ID)
@PrefixGameTestTemplate(false)
public final class PocketTests {
    /** What the computer of a player does with the messages of the server. */
    static final class Client {
        final ServerPlayer player;
        PocketPayloads.Open open;
        PocketKhlop mine, other;
        boolean second, holding;
        int ticks, cables;

        Client(ServerPlayer player) {
            this.player = player;
            Map<ResourceLocation, NetworkChannel> channels = new HashMap<>();
            for (var type : new CustomPacketPayload.Type<?>[] {PocketPayloads.Open.TYPE, PocketPayloads.Change.TYPE, PocketPayloads.Pair.TYPE, PocketPayloads.Tick.TYPE,
                    PocketPayloads.Cable.TYPE, PocketPayloads.RomFile.TYPE}) {
                channels.put(type.id(), new NetworkChannel(type.id(), "test"));
            }
            ChannelAttributes.setPayloadSetup(player.connection.getConnection(), new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY, channels)));
        }

        static PocketRom rom(String cartridge) {
            try {
                return PocketRom.of(Cartridges.ofTheMod(cartridge));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        void receive() {
            EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
            channel.runPendingTasks();
            channel.flushOutbound();
            for (Object message = channel.readOutbound(); message != null; message = channel.readOutbound()) {
                if (message instanceof ClientboundCustomPayloadPacket packet) {
                    take(packet.payload());
                }
            }
        }

        private void take(CustomPacketPayload payload) {
            switch (payload) {
                case PocketPayloads.Open begun -> {
                    open = begun;
                    mine = begun.state().length > 0 ? PocketKhlop.load(rom(begun.cartridge()), Cartridges.unpack(begun.state())) : null;
                    mine = mine != null && mine.isColoured() == begun.coloured() ? mine : new PocketKhlop(rom(begun.cartridge()), 5, begun.coloured());
                    if (begun.state().length == 0 && begun.battery().length > 0) {
                        mine.insertBattery(Cartridges.unpack(begun.battery()));
                    }
                }
                case PocketPayloads.Change change -> {
                    if (mine == null) {
                        return;  // the server asks each second until it has the answer
                    }
                    other = null;
                    holding = change.mode() == Mode.HOLD;
                    if (holding) {
                        save(Reason.HELD);
                    } else if (change.mode() == Mode.CLOSE) {
                        close();
                    }
                }
                case PocketPayloads.Pair pair -> {
                    second = pair.second();
                    mine = PocketKhlop.load(rom(open.cartridge()), Cartridges.unpack(second ? pair.secondState() : pair.firstState()));
                    other = PocketKhlop.load(rom(pair.otherCartridge()), Cartridges.unpack(second ? pair.firstState() : pair.secondState()));
                    holding = false;
                }
                case PocketPayloads.Tick tick -> {
                    ticks++;
                    for (int i = 0; i < 3; i++) {
                        PocketKhlop.frame(second ? other : mine, tick.first(), second ? mine : other, tick.second());
                    }
                    mine.takeSound();
                    other.takeSound();
                }
                case PocketPayloads.Cable cable -> cables++;
                default -> { }
            }
        }

        void save(Reason reason) {
            byte[] state = Cartridges.pack(mine.save());
            for (int from = 0; from < state.length; from += 5000) {  // smaller than needed, to have some parts
                int to = Math.min(from + 5000, state.length);
                Pockets.receive(player, new PocketPayloads.Save(reason, to == state.length, Arrays.copyOfRange(state, from, to)));
            }
        }

        void close() {
            save(Reason.CLOSED);
            mine = other = null;
        }

        void frames(int buttons, int count) {
            for (int i = 0; i < count; i++) {
                mine.frame(buttons);
                mine.takeSound();
            }
        }

        long first() { return (second ? other : mine).checksum(); }
    }

    private static ItemStack console(String cells) {
        ItemStack stack = Registry.POCKET.toStack();
        return TestPower.exists() && cells != null ? TestPower.cells(stack, cells, 1) : stack;
    }

    private static void use(ServerPlayer player, ItemStack stack) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        use(player);
    }

    private static void use(ServerPlayer player) { player.getMainHandItem().use(player.level(), player, InteractionHand.MAIN_HAND); }

    /** With this cartridge and with cells, in the second hand. */
    private static ItemStack ready(ServerPlayer player, ItemStack cartridge) { return ready(player, cartridge, Registry.POCKET.toStack()); }

    private static ItemStack ready(ServerPlayer player, ItemStack cartridge, ItemStack console) {
        TestPower.cells(console, "alkaline", 1);
        player.setItemInHand(InteractionHand.OFF_HAND, console);
        use(player, cartridge);
        return console;
    }

    static void play(ServerPlayer player) { player.getOffhandItem().use(player.level(), player, InteractionHand.OFF_HAND); }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void theGameWaitsInThePocket(GameTestHelper test) {
        ServerPlayer player = ComputerTests.enter(test);
        Client client = new Client(player);
        ItemStack console = console(null);
        player.setItemInHand(InteractionHand.OFF_HAND, console);
        play(player);
        client.receive();
        test.assertTrue(client.open == null, "no cartridge");
        use(player, Registry.POCKET_CARTRIDGE_WRITTEN.toStack());
        test.assertTrue(PocketItem.cartridge(console).isEmpty() && !player.getMainHandItem().isEmpty(), "nothing is on it");
        ItemStack forged = Registry.POCKET_CARTRIDGE_WRITTEN.toStack();
        forged.set(Registry.CARTRIDGE_FILE.get(), "../../server.properties");
        use(player, forged);
        test.assertTrue(PocketItem.cartridge(console).isEmpty(), "files are off");
        use(player, Registry.POCKET_CARTRIDGE_MINES.toStack());
        test.assertTrue(PocketItem.cartridge(console).is(Registry.POCKET_CARTRIDGE_MINES.get()) && player.getMainHandItem().isEmpty(), "it goes in");
        use(player, Registry.POCKET_CARTRIDGE_SNAKE.toStack());
        test.assertTrue(PocketItem.cartridge(console).is(Registry.POCKET_CARTRIDGE_SNAKE.get()) && player.getMainHandItem().is(Registry.POCKET_CARTRIDGE_MINES.get()),
                "they change places");
        if (TestPower.exists()) {
            play(player);
            client.receive();
            test.assertTrue(client.open == null, "no cells");
            TestPower.cells(console, "alkaline", 1);
        }
        play(player);
        client.receive();
        test.assertTrue(client.open != null && client.open.state().length == 0, "it starts");
        client.frames(0, 200);
        client.frames(PocketKhlop.START, 5);
        client.frames(0, 60);
        long before = client.mine.checksum();
        client.close();
        play(player);
        client.receive();
        test.assertTrue(client.open.state().length > 0 && client.mine.checksum() == before, "it goes on where it was");
        // A state that somebody has made up is not kept
        Pockets.receive(player, new PocketPayloads.Save(Reason.CLOSED, true, new byte[] {1, 2, 3}));
        play(player);
        client.receive();
        test.assertTrue(client.mine.checksum() == before, "still the good one");
        test.runAfterDelay(45, () -> {
            if (TestPower.exists()) {
                test.assertTrue(((PocketItem) console.getItem()).percent(console) > 95, "the cells last for hours");
                TestPower.cells(console, "alkaline", 0);
            }
            test.runAfterDelay(25, () -> {
                client.receive();
                test.assertTrue((client.mine == null) == TestPower.exists(), "flat cells close it");
                if (client.mine != null) {
                    client.close();
                }
                var id = console.get(Registry.DISK_ID.get());
                Pockets.press(player, new PocketPayloads.Press(java.util.UUID.randomUUID(), Action.EJECT));
                test.assertFalse(PocketItem.cartridge(console).isEmpty(), "that is another console");
                Pockets.press(player, new PocketPayloads.Press(id, Action.EJECT));
                test.assertTrue(PocketItem.cartridge(console).isEmpty()
                        && player.getInventory().hasAnyMatching(s -> s.is(Registry.POCKET_CARTRIDGE_SNAKE.get())), "the cartridge is back");
                ComputerTests.leave(test, player);
                test.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void twoPlayWithTheCable(GameTestHelper test) {
        ServerPlayer player = ComputerTests.enter(test), friend = ComputerTests.enter(test);
        Client one = new Client(player), two = new Client(friend);
        test.onEachTick(() -> {
            one.receive();
            two.receive();
        });
        ready(player, Registry.POCKET_CARTRIDGE_SNAKE.toStack());
        player.setItemInHand(InteractionHand.MAIN_HAND, Registry.LINK_CABLE.toStack());
        player.getMainHandItem().interactLivingEntity(player, friend, InteractionHand.MAIN_HAND);
        play(player);
        one.receive();
        test.assertFalse(one.holding, "the friend has no console, so no cable");
        one.frames(0, 150);
        ready(friend, Registry.POCKET_CARTRIDGE_SNAKE.toStack(), Registry.POCKET_COLOUR.toStack());  // colours do not matter to the cable
        player.getMainHandItem().interactLivingEntity(player, friend, InteractionHand.MAIN_HAND);
        test.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    test.assertTrue(one.holding && one.ticks == 0 && !Pockets.isPlayingTogether(player), "waits for the friend");
                    play(friend);
                })
                .thenIdle(30)
                .thenExecute(() -> {
                    test.assertTrue(Pockets.isPlayingTogether(friend) && one.ticks > 20 && one.ticks == two.ticks && one.cables > 1, "both play: " + one.ticks + ", " + two.ticks);
                    test.assertTrue(!one.second && two.second && one.first() == two.first(), "both computers have the same");
                    test.assertTrue(!one.mine.isColoured() && two.mine.isColoured() && one.other.isColoured() && !two.other.isColoured(), "one of them has colours");
                    Pockets.buttons(player, (byte) PocketKhlop.START);
                    Pockets.buttons(friend, (byte) PocketKhlop.DOWN);
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    test.assertTrue(one.ticks == two.ticks && one.first() == two.first() && one.mine.checksum() == two.other.checksum(), "with buttons, too");
                    two.close();
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    test.assertTrue(one.holding && !Pockets.isPlayingTogether(player), "the friend has closed it, so it waits");
                    play(friend);
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    test.assertTrue(Pockets.isPlayingTogether(player) && one.first() == two.first(), "on it goes");
                    friend.moveTo(friend.position().add(7, 0, 0));
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    test.assertTrue(one.other == null && !one.holding && !two.holding && !Pockets.isPlayingTogether(player), "the cable is too short, each goes on alone");
                    test.assertTrue(player.getMainHandItem().is(Registry.LINK_CABLE.get()), "and is not lost");
                    one.close();
                    ComputerTests.leave(test, player);
                    ComputerTests.leave(test, friend);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty")
    public static void smallCartridgesTakeOnlyTheirGames(GameTestHelper test) {
        ItemStack chip = Registry.EPROM_WRITTEN.toStack();
        chip.set(Registry.GAME.get(), new tactcraft.mod.console.WrittenGame("0".repeat(40), "MINE", true));
        test.assertTrue(craft(test, chip, Registry.POCKET_CARTRIDGE_BLANK.toStack()).is(Registry.POCKET_CARTRIDGE_WRITTEN.get()), "fits");
        test.assertTrue(craft(test, chip, Registry.CARTRIDGE_BLANK.toStack()).isEmpty(), "a small game in a large cartridge");
        chip.set(Registry.GAME.get(), new tactcraft.mod.console.WrittenGame("0".repeat(40), "MINE", false));
        test.assertTrue(craft(test, chip, Registry.POCKET_CARTRIDGE_BLANK.toStack()).isEmpty(), "a large game in a small cartridge");
        test.assertTrue(craft(test, chip, Registry.CARTRIDGE_BLANK.toStack()).is(Registry.CARTRIDGE_WRITTEN.get()), "as before");
        test.succeed();
    }

    /** An ordinary console gets its colours: the cartridge stays, the game starts anew, and four cells come back. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aConsoleGetsColours(GameTestHelper test) {
        ServerPlayer player = ComputerTests.enter(test);
        Client client = new Client(player);
        ItemStack console = ready(player, Registry.POCKET_CARTRIDGE_MINES.toStack());
        play(player);
        client.receive();
        test.assertFalse(client.mine.isColoured(), "still green");
        client.frames(0, 150);
        client.close();
        ItemStack[] grid = {new ItemStack(Items.RED_DYE), new ItemStack(Items.BLUE_DYE), console, new ItemStack(Items.GREEN_DYE)};
        ItemStack coloured = craft(test, grid);
        test.assertTrue(coloured.is(Registry.POCKET_COLOUR.get()) && PocketItem.cartridge(coloured).is(Registry.POCKET_CARTRIDGE_MINES.get()), "with the cartridge");
        CraftingInput input = CraftingInput.of(2, 2, List.of(grid));
        var recipe = test.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, test.getLevel()).orElseThrow().value();
        test.assertTrue(recipe.getRemainingItems(input).stream().filter(s -> !s.isEmpty()).count() == (TestPower.exists() ? 4 : 0), "the cells come back");
        test.assertTrue(craft(test, coloured, grid[0], grid[1], grid[3]).isEmpty(), "it has colours already");
        player.setItemInHand(InteractionHand.OFF_HAND, coloured);
        if (TestPower.exists()) {
            play(player);
            client.receive();
            test.assertTrue(client.mine == null, "no cells yet");
            TestPower.cells(coloured, "nimh", 1);
        }
        play(player);
        client.receive();
        test.assertTrue(client.open.coloured() && client.mine.isColoured(), "it starts with colours");
        client.frames(0, 150);
        long before = client.mine.checksum();
        client.close();
        play(player);
        client.receive();
        test.assertTrue(client.mine.isColoured() && client.mine.checksum() == before, "it goes on where it was");
        // Nobody can make it a green one again
        Client green = new Client(player);
        green.mine = new PocketKhlop(Client.rom(client.open.cartridge()), 1);
        green.save(Reason.CLOSED);
        play(player);
        client.receive();
        test.assertTrue(client.mine.isColoured() && client.mine.checksum() == before, "such a state is not kept");
        client.close();
        ComputerTests.leave(test, player);
        test.succeed();
    }

    private static ItemStack craft(GameTestHelper test, ItemStack... stacks) {
        CraftingInput input = CraftingInput.of(stacks.length, 1, List.of(stacks));
        var level = test.getLevel();
        return level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).map(r -> r.value().assemble(input, level.registryAccess())).orElse(ItemStack.EMPTY);
    }
}
