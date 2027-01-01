package tactcraft.mod.console;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import tactcraft.console.Rom;
import tactcraft.console.Simeiko;
import tactcraft.emulator.ChipLink;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.ParallelEnd;
import tactcraft.mod.block.ParallelPeer;
import tactcraft.mod.network.ConsolePayloads;
import tactcraft.mod.power.MainsPower;
import tactcraft.mod.tv.AvCables;
import tactcraft.mod.tv.AvSource;
import tactcraft.mod.tv.TvBlockEntity;
import tactcraft.mod.printer.Sticker;
import tactcraft.mod.tv.TvInput;

/**
 * The 8-bit console. The game itself runs on the computers of the players who see it. Each of them gets the same buttons for
 * the same ticks, so all have the same game. One of them, the host, sends its state now and then: for those who come later,
 * for the save, and for the battery of the cartridge. While nobody looks, the game waits.
 */
public final class ConsoleBlockEntity extends BlockEntity implements MainsPower.Appliance, AvSource, ParallelPeer {
    /** Televisions with an aerial socket find it there. */
    public static final int CHANNEL = 3;
    public static final int GAMEPADS = 2;
    private static final double WATTS = 7, SIGHT = 24, CORD = 6;
    private static final Vec3 CARTRIDGE_SOCKET = new Vec3(8, 5.8, 9.4);
    private static final int CHECK_INTERVAL = 4, WAKE_PATIENCE = 100;
    /** How often the host sends its state, and how much may pass without one before the game waits, in ticks. */
    private static final int STATE_INTERVAL = 200, MOST_TICKS = 1200;

    private final MainsPower mains = MainsPower.of(this, this::demand, new MainsPower.Inlet(11.5, 2, 13.3, MainsPower.Plug.DC_12));
    private final Map<TvInput, BlockPos> televisions = new EnumMap<>(TvInput.class);
    private final boolean[] plugged = new boolean[GAMEPADS];
    private final UUID[] hands = new UUID[GAMEPADS];
    private final byte[] buttons = new byte[GAMEPADS];
    private ItemStack cartridge = ItemStack.EMPTY;
    /** Only for clients, which do not know the cartridge. */
    private Sticker sticker;
    /** Of a cartridge for trying games out. */
    private final ParallelEnd cable = new ParallelEnd(this);
    private final ChipLink link = new ChipLink(ChipLink.CARTRIDGE, WrittenGame::judgeLarge);
    private boolean dev;
    /** Nothing has come over the cable yet. */
    private boolean isEmpty;
    private boolean on, resetPressed;
    private int ticksSinceLoad;
    private Game game;
    /** What was saved of a game until it goes on. The files of the world cannot be read while blocks are loaded. */
    private CompoundTag interrupted;
    /** Games that have ended, whose last state is on its way: by session. */
    private final Map<Integer, Game> ending = new HashMap<>();

    /** From switching on to switching off. */
    private static final class Game {
        final String cartridge;
        final UUID battery;
        final byte[] file;
        final Rom rom;
        final int session = ThreadLocalRandom.current().nextInt();
        byte[] state = {}, memory = {};
        int stateTick, tick;
        /** What happened since that state. */
        ByteArrayOutputStream log = new ByteArrayOutputStream();
        Set<UUID> viewers = new HashSet<>();
        final Set<UUID> served = new HashSet<>();
        UUID host;
        int asked;
        long endedAt;

        Game(String cartridge, UUID battery, byte[] file) {
            this.cartridge = cartridge;
            this.battery = battery;
            this.file = file;
            rom = Rom.of(file);
        }
    }

    public ConsoleBlockEntity(BlockPos pos, BlockState state) { super(Registry.CONSOLE_ENTITY.get(), pos, state); }

    @Override
    public MainsPower mains() { return mains; }

    private double demand() { return on ? WATTS : 0; }

    public boolean isLit() { return getBlockState().getValue(ConsoleBlock.LIT); }

    public boolean isPlugged(int gamepad) { return plugged[gamepad]; }

    /** Who has this gamepad, or null. */
    public UUID hand(int gamepad) { return hands[gamepad]; }

    /** For tests: how many ticks of a game there have been, or -1. */
    public int gameTicks() {
        return game != null ? game.tick : interrupted != null ? interrupted.getByteArray("ticks").length / ConsolePayloads.TICK_BYTES : -1;
    }

    /** The game goes on where it was, if it is still the same. */
    private void resume() {
        if (interrupted != null && game.rom.id() == interrupted.getLong("rom")) {
            game.state = interrupted.getByteArray("state");
            byte[] ticks = interrupted.getByteArray("ticks");
            game.tick = ticks.length / ConsolePayloads.TICK_BYTES;
            game.log.write(ticks, 0, game.tick * ConsolePayloads.TICK_BYTES);
        }
        interrupted = null;
    }

    // ---- What a player does ----

    public void togglePower() {
        on = !on;
        mains.reset();
        level.playSound(null, worldPosition, Registry.SOUND_POWER_SWITCH.get(), SoundSource.BLOCKS, 0.4F, 1.3F);
        update();
        tellClients();
    }

    public void reset() {
        resetPressed = true;
        Cables.click(level, worldPosition, 1.4F);
    }

    void insert(Player player, ItemStack stack) {
        if (!cartridge.isEmpty()) {
            Cables.say(player, "console_full");
            return;
        }
        CartridgeItem kind = (CartridgeItem) stack.getItem();
        String contents = kind.contents(stack);
        try {
            if (kind.isDev() && !holdsGame(contents)) {
                contents = CartridgeItem.DEV;  // it gets one here
            } else if (contents == null) {
                Cables.say(player, "cartridge_empty");
                return;
            }
            if (!contents.equals(CartridgeItem.DEV)) {
                Cartridges.load(level.getServer(), contents);
            }
        } catch (IOException e) {
            Cables.say(player, "cartridge_lost");
            return;
        } catch (IllegalArgumentException e) {
            Cables.say(player, "cartridge_" + e.getMessage());
            return;
        }
        if (!stack.has(Registry.DISK_ID.get())) {
            stack.set(Registry.DISK_ID.get(), UUID.randomUUID());
        }
        cartridge = stack.consumeAndReturn(1, player);
        isEmpty = false;
        loadedOrNot();
    }

    private boolean holdsGame(String contents) {
        try {
            Cartridges.load(level.getServer(), contents);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    void eject(Player player) {
        endGame();
        if (cable.disconnect()) {
            player.getInventory().placeItemBackInInventory(Registry.PARALLEL_CABLE.toStack());
        }
        player.getInventory().placeItemBackInInventory(cartridge);
        cartridge = ItemStack.EMPTY;
        loadedOrNot();
    }

    private void loadedOrNot() {
        dev = cartridge.is(Registry.CARTRIDGE_DEV.get());
        tellClients();
        level.setBlock(worldPosition, getBlockState().setValue(ConsoleBlock.LOADED, !cartridge.isEmpty()), Block.UPDATE_ALL);
        Cables.click(level, worldPosition, cartridge.isEmpty() ? 0.7F : 0.9F);
        setChanged();
    }

    void plugIn(Player player, ItemStack stack) {
        int free = !plugged[0] ? 0 : !plugged[1] ? 1 : -1;
        if (free < 0) {
            Cables.say(player, "port_taken");
            return;
        }
        stack.consume(1, player);
        plugged[free] = true;
        Cables.click(level, worldPosition, 1.2F);
        tellClients();
    }

    /** With a screwdriver: gamepads in front, cables behind. */
    void unplug(Player player, boolean front) {
        if (front) {
            int last = plugged[1] ? 1 : plugged[0] ? 0 : -1;
            if (last >= 0) {
                plugged[last] = false;
                putDown(last);
                player.getInventory().placeItemBackInInventory(Registry.CONSOLE_GAMEPAD.toStack());
                Cables.click(level, worldPosition, 0.8F);
                tellClients();
            }
            return;
        }
        if (cable.disconnect()) {
            Cables.click(level, worldPosition, 0.8F);
            player.getInventory().placeItemBackInInventory(Registry.PARALLEL_CABLE.toStack());
            return;
        }
        for (TvInput kind : TvInput.values()) {
            if (television(kind) != null && AvCables.pull(player, (TvBlockEntity) level.getBlockEntity(television(kind)), kind)) {
                return;
            }
        }
    }

    /** Gives the player a gamepad, if there is one. */
    public void play(ServerPlayer player) {
        int free = -1;
        for (int i = GAMEPADS - 1; i >= 0; i--) {
            if (player.getUUID().equals(hands[i])) {
                free = i;
                break;
            }
            if (plugged[i] && hands[i] == null) {
                free = i;
            }
        }
        if (free < 0) {
            Cables.say(player, plugged[0] || plugged[1] ? "gamepads_taken" : "no_gamepad");
            return;
        }
        if (!isNear(player)) {
            Cables.say(player, "gamepad_cord");
            return;
        }
        hands[free] = player.getUUID();
        buttons[free] = 0;
        tellClients();
        if (player.connection.hasChannel(ConsolePayloads.Play.TYPE)) {
            player.connection.send(new ConsolePayloads.Play(worldPosition, (byte) free));
        }
    }

    private boolean isNear(Player player) { return player.isAlive() && player.level() == level && player.position().closerThan(worldPosition.getCenter(), CORD); }

    private void putDown(int gamepad) {
        hands[gamepad] = null;
        buttons[gamepad] = 0;
        tellClients();
    }

    /** From the client of the player who has a gamepad. */
    public void press(Player player, byte now, boolean held) {
        for (int i = 0; i < GAMEPADS; i++) {
            if (player.getUUID().equals(hands[i])) {
                buttons[i] = now;
                if (!held) {
                    putDown(i);
                }
            }
        }
    }

    // ---- The game ----

    void serverTick() {
        cable.check();
        link.setOn(dev);  // its battery is enough for its memory
        ChipLink.File sent = link.takeFile();
        if (sent != null && dev) {
            receive(sent);
        }
        if (mains.isPresent()) {
            ticksSinceLoad = WAKE_PATIENCE;
        } else if (ticksSinceLoad < WAKE_PATIENCE) {
            ticksSinceLoad++;
        }
        boolean check = level.getGameTime() % CHECK_INTERVAL == 0;
        if (check) {
            update();
            ending.values().removeIf(old -> level.getGameTime() - old.endedAt > 100);
            for (int i = 0; i < GAMEPADS; i++) {
                if (hands[i] != null && !(level.getPlayerByUUID(hands[i]) instanceof Player player && isNear(player))) {
                    putDown(i);
                }
            }
        }
        if (game != null) {
            if (check) {
                findViewers();
            }
            tickGame();
        } else {
            resetPressed = false;
        }
    }

    /** The computer has sent a new game: it starts at once. */
    private void receive(ChipLink.File sent) {
        try {
            WrittenGame.store(level.getServer(), cartridge.get(Registry.DISK_ID.get()).toString(), sent.data());
        } catch (IOException e) {
            TactCraft.LOG.error("Cannot keep a game", e);
            return;
        }
        endGame();
        isEmpty = false;
        Cables.click(level, worldPosition, 1.5F);
        update();
    }

    private void update() {
        boolean lit = on && (mains.isPresent() || isLit() && ticksSinceLoad < WAKE_PATIENCE);
        if (lit != isLit()) {
            level.setBlock(worldPosition, getBlockState().setValue(ConsoleBlock.LIT, lit), Block.UPDATE_ALL);
        }
        if (!lit) {
            endGame();
        } else if (game == null && !cartridge.isEmpty() && !isEmpty) {
            startGame();
        }
    }

    private void startGame() {
        if (dev && !holdsGame(((CartridgeItem) cartridge.getItem()).contents(cartridge))) {
            isEmpty = true;
            return;
        }
        String contents = ((CartridgeItem) cartridge.getItem()).contents(cartridge);
        try {
            game = new Game(contents, cartridge.get(Registry.DISK_ID.get()), Cartridges.load(level.getServer(), contents));
            game.memory = game.battery != null && game.rom.battery() ? Cartridges.pack(Cartridges.battery(level.getServer(), game.battery)) : new byte[0];
            resume();
        } catch (IOException | IllegalArgumentException e) {
            TactCraft.LOG.warn("The cartridge at {} does not start: {}", worldPosition, e.getMessage());
            on = false;  // it was there when it was put in
            tellClients();
        }
        setChanged();
    }

    private void endGame() {
        interrupted = null;
        if (game != null) {
            for (UUID viewer : game.viewers) {
                send(viewer, new ConsolePayloads.Stop(worldPosition, viewer.equals(game.host)));
            }
            game.endedAt = level.getGameTime();
            ending.put(game.session, game);
            game = null;
            setChanged();
        }
    }

    private void send(UUID to, net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
        if (level.getServer().getPlayerList().getPlayer(to) instanceof ServerPlayer player && player.connection.hasChannel(payload.type())) {
            player.connection.send(payload);
        }
    }

    /** Whether this player needs the picture: at a television that shows it, or with a gamepad. */
    private boolean looks(ServerPlayer player) {
        if (player.getUUID().equals(hands[0]) || player.getUUID().equals(hands[1])) {
            return true;
        }
        for (TvInput kind : TvInput.values()) {
            BlockPos at = television(kind);
            if (at != null && player.blockPosition().closerThan(at, SIGHT) && level.getBlockEntity(at) instanceof TvBlockEntity tv && tv.isLit()
                    && worldPosition.equals(tv.shownSource())) {
                return true;
            }
        }
        return false;
    }

    private void findViewers() {
        Set<UUID> now = new HashSet<>();
        for (ServerPlayer player : ((ServerLevel) level).players()) {
            if (player.connection.hasChannel(ConsolePayloads.Tick.TYPE) && looks(player)) {
                now.add(player.getUUID());
                if (!game.viewers.contains(player.getUUID())) {
                    player.connection.send(new ConsolePayloads.Start(worldPosition, game.cartridge, game.rom.id(), game.session, game.stateTick, game.state,
                            game.memory, game.log.toByteArray()));
                }
            }
        }
        for (UUID before : game.viewers) {
            if (!now.contains(before)) {
                send(before, new ConsolePayloads.Stop(worldPosition, before.equals(game.host)));
            }
        }
        game.viewers = now;
        // When all are gone, the last state of the last host is still on its way
        boolean silent = game.tick - game.stateTick > MOST_TICKS / 2 && game.tick - game.asked >= STATE_INTERVAL && now.size() > 1;
        if (!now.isEmpty() && (silent || !now.contains(game.host))) {
            UUID old = game.host;
            // Whoever holds a gamepad; else anybody
            game.host = !silent && now.contains(hands[0]) ? hands[0] : !silent && now.contains(hands[1]) ? hands[1]
                    : now.stream().filter(viewer -> !viewer.equals(old)).findAny().orElseThrow();
            game.asked = game.tick;
        }
    }

    private void tickGame() {
        if (game.viewers.isEmpty() || game.tick - game.stateTick >= MOST_TICKS) {
            return;
        }
        boolean ask = game.tick - game.asked >= STATE_INTERVAL;
        if (ask) {
            game.asked = game.tick;
        }
        game.tick++;
        game.log.write(buttons[0]);
        game.log.write(buttons[1]);
        game.log.write(resetPressed ? 1 : 0);
        for (UUID viewer : game.viewers) {
            send(viewer, new ConsolePayloads.Tick(worldPosition, buttons[0], buttons[1], resetPressed, ask && viewer.equals(game.host)));
        }
        resetPressed = false;  // only now: while nobody looks, the game waits, and so does the button
    }

    /** From the host. What a player's computer says is checked: it must be a state of this cartridge that does no harm. */
    public void receiveState(Player from, ConsolePayloads.State payload) {
        Game of = game != null && game.session == payload.session() ? game : ending.get(payload.session());
        if (of == null || payload.tick() <= of.stateTick || payload.tick() > of.tick || !from.getUUID().equals(of.host)) {
            return;
        }
        byte[] state = Cartridges.unpack(payload.state());
        Simeiko console = state == null ? null : Simeiko.load(of.rom, state);
        if (console == null) {
            TactCraft.LOG.warn("{} sent a damaged state of the console at {}", from.getScoreboardName(), worldPosition);
            return;
        }
        byte[] log = of.log.toByteArray();
        int passed = (payload.tick() - of.stateTick) * ConsolePayloads.TICK_BYTES;
        of.log = new ByteArrayOutputStream();
        of.log.write(log, passed, log.length - passed);
        of.state = payload.state();
        of.memory = new byte[0];
        of.stateTick = payload.tick();
        if (of.battery != null && of.rom.battery()) {
            Cartridges.keep(level.getServer(), of.battery, console.battery());
        }
        setChanged();
    }

    /** A client does not have this file yet. */
    public void sendRom(ServerPlayer to, long id) {
        if (game != null && game.rom.id() == id && game.viewers.contains(to.getUUID()) && game.served.add(to.getUUID())) {
            to.connection.send(new ConsolePayloads.RomFile(worldPosition, id, game.file));
        }
    }

    // ---- Cables ----

    @Override
    public ParallelEnd parallelEnd() { return cable; }

    @Override
    public ChipLink link() { return link; }

    /** At the back of the cartridge. */
    @Override
    public Vec3 parallelSocket() { return dev ? CARTRIDGE_SOCKET : null; }

    @Override
    public boolean hasSocket(TvInput kind) { return kind != TvInput.SCART; }

    @Override
    public boolean hasSound() { return true; }

    @Override
    public BlockPos television(TvInput kind) {
        BlockPos pos = televisions.get(kind);
        return pos != null && level.isLoaded(pos) && level.getBlockEntity(pos) instanceof TvBlockEntity tv && worldPosition.equals(tv.source(kind)) ? pos : null;
    }

    @Override
    public boolean attachTelevision(TvInput kind, BlockPos pos) {
        BlockPos other = television(kind);
        if (other != null && !other.equals(pos)) {
            return false;
        }
        if (!pos.equals(televisions.put(kind, pos.immutable()))) {
            tellClients();
        }
        return true;
    }

    /** What a player should know who has a gamepad and sees no game, or null when there is one. */
    public Component problem() {
        if (!isLit()) {
            return Component.translatable("message.tactcraft." + (on ? "console_unplugged" : "console_off"));
        }
        if (!getBlockState().getValue(ConsoleBlock.LOADED)) {
            return Component.translatable("message.tactcraft.console_no_cartridge");
        }
        if (dev && game == null) {
            return Component.translatable("message.tactcraft.console_dev_empty");
        }
        String worst = "console_no_tv";
        for (TvInput kind : TvInput.values()) {
            if (television(kind) != null && level.getBlockEntity(television(kind)) instanceof TvBlockEntity tv) {
                if (tv.isLit() && worldPosition.equals(tv.shownSource())) {
                    return null;
                }
                worst = !tv.isLit() ? "console_tv_off" : kind == TvInput.ANTENNA ? "console_tv_channel" : "console_tv_input";
            }
        }
        return Component.translatable("message.tactcraft." + worst);
    }

    void dropContents() {
        endGame();
        if (cable.disconnect()) {
            Cables.drop(level, worldPosition, Registry.PARALLEL_CABLE);
        }
        if (!cartridge.isEmpty()) {
            Block.popResource(level, worldPosition, cartridge);
            cartridge = ItemStack.EMPTY;
        }
        for (boolean gamepad : plugged) {
            if (gamepad) {
                Cables.drop(level, worldPosition, Registry.CONSOLE_GAMEPAD);
            }
        }
    }

    // ---- Saving ----

    private void tellClients() {
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        mains.attach();
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        mains.detach();
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveSettings(tag);
        for (int i = 0; i < GAMEPADS; i++) {
            if (hands[i] != null) {
                tag.putUUID("hand" + i, hands[i]);
            }
        }
        if (Sticker.of(cartridge) != null) {
            Sticker.CODEC.encodeStart(NbtOps.INSTANCE, Sticker.of(cartridge)).ifSuccess(data -> tag.put("sticker", data));
        }
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    /** On the cartridge, or null. */
    public Sticker sticker() { return sticker; }

    private void saveSettings(CompoundTag tag) {
        tag.putBoolean("on", on);
        tag.putBoolean("dev", dev);
        cable.save(tag);
        tag.putInt("gamepads", (plugged[0] ? 1 : 0) | (plugged[1] ? 2 : 0));
        CompoundTag cables = new CompoundTag();
        televisions.forEach((kind, pos) -> cables.put(kind.name(), NbtUtils.writeBlockPos(pos)));
        tag.put("televisions", cables);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        saveSettings(tag);
        mains.save(tag);
        if (!cartridge.isEmpty()) {
            tag.put("cartridge", cartridge.save(registries));
        }
        if (game == null && interrupted != null) {
            tag.put("game", interrupted);
        }
        if (game != null) {
            CompoundTag saved = new CompoundTag();
            saved.putLong("rom", game.rom.id());
            saved.putByteArray("state", game.state);
            saved.putByteArray("ticks", game.log.toByteArray());
            tag.put("game", saved);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        on = tag.getBoolean("on");
        dev = tag.getBoolean("dev");
        cable.load(tag);
        for (int i = 0; i < GAMEPADS; i++) {
            plugged[i] = (tag.getInt("gamepads") >> i & 1) != 0;
            hands[i] = tag.hasUUID("hand" + i) ? tag.getUUID("hand" + i) : null;  // only for clients
        }
        televisions.clear();
        for (TvInput kind : TvInput.values()) {
            NbtUtils.readBlockPos(tag.getCompound("televisions"), kind.name()).ifPresent(pos -> televisions.put(kind, pos));
        }
        mains.load(tag);
        cartridge = ItemStack.parseOptional(registries, tag.getCompound("cartridge"));
        sticker = tag.contains("sticker") ? Sticker.CODEC.parse(NbtOps.INSTANCE, tag.get("sticker")).result().orElse(null) : null;
        interrupted = tag.contains("game") ? tag.getCompound("game") : null;
    }
}
