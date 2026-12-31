package tactcraft.mod.pocket;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import tactcraft.console.PocketKhlop;
import tactcraft.console.PocketRom;
import tactcraft.mod.Registry;
import tactcraft.mod.TactCraft;
import tactcraft.mod.block.Cables;
import tactcraft.mod.console.Cartridges;
import tactcraft.mod.network.PocketPayloads;
import tactcraft.mod.network.PocketPayloads.Mode;
import tactcraft.mod.network.PocketPayloads.Reason;

/** The server's part of the pocket consoles: it keeps what they remember and passes buttons through the cables. It never runs a game. */
public final class Pockets {
    /** Length of the cable, and how far one may see it. */
    private static final double CABLE = 5, SIGHT = 48;
    private static final int SECOND = 20, LARGEST_STATE = 100_000;
    /** More often than this no computer needs to send a state on its own. */
    private static final int KEEP_INTERVAL = 100;

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final List<Link> LINKS = new ArrayList<>();

    private Pockets() { }

    /** A player who looks at the screen of a console. */
    private static final class Session {
        final UUID device, cartridgeId;
        final boolean coloured;
        final String cartridge;
        final byte[] file;
        final PocketRom rom;
        byte buttons;
        /** Its state for the start with a cable. */
        byte[] held;
        final ByteArrayOutputStream incoming = new ByteArrayOutputStream();
        long keptAt = Long.MIN_VALUE / 2;

        Session(UUID device, boolean coloured, UUID cartridgeId, String cartridge, byte[] file) {
            this.device = device;
            this.coloured = coloured;
            this.cartridgeId = cartridgeId;
            this.cartridge = cartridge;
            this.file = file;
            rom = PocketRom.of(file);
        }
    }

    /** A cable. The first player has brought it. */
    private static final class Link {
        final ServerPlayer first, second;
        boolean paired;

        Link(ServerPlayer first, ServerPlayer second) {
            this.first = first;
            this.second = second;
        }

        boolean has(Player player) { return first == player || second == player; }

        ServerPlayer other(Player player) { return first == player ? second : first; }
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            SESSIONS.remove(event.getEntity().getUUID());
            unplug(linkOf(event.getEntity()));
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
            SESSIONS.clear();
            LINKS.clear();
        });
    }

    private static boolean send(ServerPlayer to, CustomPacketPayload payload) {
        boolean can = to.connection != null && to.connection.hasChannel(payload.type());
        if (can) {
            to.connection.send(payload);
        }
        return can;
    }

    private static Session session(Player player) { return SESSIONS.get(player.getUUID()); }

    private static Link linkOf(Player player) { return LINKS.stream().filter(link -> link.has(player)).findAny().orElse(null); }

    /** For tests. */
    public static boolean isPlayingTogether(Player player) { return linkOf(player) instanceof Link link && link.paired; }

    private static ItemStack find(Player player, Predicate<ItemStack> which) {
        for (InteractionHand hand : InteractionHand.values()) {
            if (which.test(player.getItemInHand(hand))) {
                return player.getItemInHand(hand);
            }
        }
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (which.test(player.getInventory().getItem(i))) {
                return player.getInventory().getItem(i);
            }
        }
        return ItemStack.EMPTY;
    }

    private static boolean isConsole(ItemStack stack) { return stack.getItem() instanceof PocketItem; }

    private static ItemStack device(Player player, UUID id) { return find(player, stack -> isConsole(stack) && id.equals(stack.get(Registry.DISK_ID.get()))); }

    private static UUID identify(ItemStack stack) {
        if (!stack.has(Registry.DISK_ID.get())) {
            stack.set(Registry.DISK_ID.get(), UUID.randomUUID());
        }
        return stack.get(Registry.DISK_ID.get());
    }

    // ---- What it remembers while nobody looks ----

    private static Path stateFile(MinecraftServer server, UUID device) {
        return server.getWorldPath(LevelResource.ROOT).resolve("tactcraft/pocket").resolve(device + ".state");
    }

    private static byte[] state(MinecraftServer server, UUID device) {
        try {
            Path file = stateFile(server, device);
            return Files.exists(file) && Files.size(file) <= LARGEST_STATE ? Files.readAllBytes(file) : new byte[0];
        } catch (IOException e) {
            TactCraft.LOG.error("Cannot read what a pocket console remembers", e);
            return new byte[0];
        }
    }

    private static void switchOff(MinecraftServer server, UUID device) {
        try {
            Files.deleteIfExists(stateFile(server, device));
        } catch (IOException e) {
            TactCraft.LOG.error("Cannot forget what a pocket console remembers", e);
        }
    }

    private static void keep(MinecraftServer server, UUID device, byte[] state) {
        try {
            Path file = stateFile(server, device);
            Files.createDirectories(file.getParent());
            Files.write(file, state);
        } catch (IOException e) {
            TactCraft.LOG.error("Cannot keep what a pocket console remembers", e);
        }
    }

    // ---- What a player does ----

    static void open(ServerPlayer player, ItemStack stack) {
        if (session(player) != null) {
            return;  // the state from the last time is still on its way
        }
        ItemStack cartridge = PocketItem.cartridge(stack);
        if (cartridge.isEmpty()) {
            Cables.say(player, "pocket_no_cartridge");
            return;
        }
        if (!((PocketItem) stack.getItem()).hasPower(stack)) {
            Cables.say(player, "pocket_no_cells");
            return;
        }
        MinecraftServer server = player.getServer();
        UUID cartridgeId = cartridge.get(Registry.DISK_ID.get());
        String contents = ((PocketCartridgeItem) cartridge.getItem()).contents(cartridge);
        Session session;
        try {
            boolean coloured = ((PocketItem) stack.getItem()).isColoured();
            session = new Session(identify(stack), coloured, cartridgeId, contents, Cartridges.loadPocket(server, contents, coloured));
        } catch (IOException e) {
            Cables.say(player, "cartridge_lost");
            return;
        } catch (IllegalArgumentException e) {
            Cables.say(player, "cartridge_" + e.getMessage());
            return;
        }
        byte[] battery = session.rom.battery() && cartridgeId != null ? Cartridges.pack(Cartridges.battery(server, cartridgeId)) : new byte[0];
        if (send(player, new PocketPayloads.Open(session.device, session.coloured, contents, session.rom.id(), state(server, session.device), battery))) {
            SESSIONS.put(player.getUUID(), session);
            arrange(linkOf(player));
        }
    }

    /** The cartridge in this hand goes into a console of the player; the one that was there comes back. */
    static void insert(ServerPlayer player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand), console = find(player, Pockets::isConsole);
        String contents = ((PocketCartridgeItem) stack.getItem()).contents(stack);
        if (console.isEmpty() || contents == null) {
            Cables.say(player, contents == null ? "cartridge_empty" : "pocket_needed");
            return;
        }
        try {
            if (PocketRom.of(Cartridges.loadPocket(player.getServer(), contents, true)).onlyColours()) {
                console = find(player, each -> each.getItem() instanceof PocketItem item && item.isColoured());
                if (console.isEmpty()) {
                    throw new IllegalArgumentException("colour");
                }
            }
        } catch (IOException e) {
            Cables.say(player, "cartridge_lost");
            return;
        } catch (IllegalArgumentException e) {
            Cables.say(player, "cartridge_" + e.getMessage());
            return;
        }
        identify(stack);
        ItemStack before = PocketItem.cartridge(console);
        PocketItem.setCartridge(console, stack.copyWithCount(1));
        switchOff(player.getServer(), identify(console));
        player.setItemInHand(hand, before);
        click(player, 1.1F);
    }

    private static void click(Player player, float pitch) {
        player.level().playSound(null, player.blockPosition(), SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.3F, pitch);
    }

    public static void press(ServerPlayer player, PocketPayloads.Press press) {
        if (press.action() == PocketPayloads.Action.UNPLUG) {
            unplug(linkOf(player));
            return;
        }
        ItemStack stack = device(player, press.device());
        if (stack.isEmpty() || session(player) != null) {  // the client closes it first
            return;
        }
        switchOff(player.getServer(), press.device());
        click(player, 0.9F);
        if (press.action() == PocketPayloads.Action.EJECT) {
            ItemStack cartridge = PocketItem.cartridge(stack);
            PocketItem.setCartridge(stack, ItemStack.EMPTY);
            player.getInventory().placeItemBackInInventory(cartridge);
        }
    }

    public static void buttons(ServerPlayer player, byte buttons) {
        if (session(player) instanceof Session session) {
            session.buttons = buttons;
        }
    }

    /** What a player's computer says is checked: it must be a state of this cartridge that does no harm. */
    public static void receive(ServerPlayer player, PocketPayloads.Save save) {
        Session session = session(player);
        if (session == null) {
            return;
        }
        if (session.incoming.size() + save.part().length <= LARGEST_STATE) {
            session.incoming.writeBytes(save.part());
        }
        if (!save.last()) {
            return;
        }
        byte[] packed = session.incoming.toByteArray();
        session.incoming.reset();
        if (save.reason() == Reason.CLOSED) {
            SESSIONS.remove(player.getUUID());
        }
        long now = player.getServer().getTickCount();
        if (save.reason() != Reason.KEEP || now - session.keptAt >= KEEP_INTERVAL) {
            session.keptAt = now;
            byte[] state = Cartridges.unpack(packed);
            PocketKhlop console = state == null ? null : PocketKhlop.load(session.rom, state);
            if (console != null && console.isColoured() == session.coloured) {
                keep(player.getServer(), session.device, packed);
                if (session.rom.battery() && session.cartridgeId != null) {
                    Cartridges.keep(player.getServer(), session.cartridgeId, console.battery());
                }
                session.held = save.reason() == Reason.HELD ? packed : session.held;
            } else if (packed.length > 0) {
                TactCraft.LOG.warn("{} sent a damaged state of a pocket console", player.getScoreboardName());
            }
        }
        Link link = linkOf(player);
        if (save.reason() == Reason.CLOSED) {
            arrange(link);
        } else if (save.reason() == Reason.HELD && link != null && !link.paired) {
            pair(link);
        }
    }

    /** A client does not have this file yet: its own, or that at the other end of the cable. */
    public static void sendRom(ServerPlayer to, long id) {
        Session other = linkOf(to) instanceof Link link ? session(link.other(to)) : null;
        for (Session session : new Session[] {session(to), other}) {
            if (session != null && session.rom.id() == id) {
                send(to, new PocketPayloads.RomFile(id, session.file));
                return;
            }
        }
    }

    // ---- The cable ----

    static void connect(ServerPlayer first, ServerPlayer second) {
        Link old = linkOf(first);
        if (old != null) {
            unplug(old);
            if (old.has(second)) {
                return;
            }
        }
        if (find(first, Pockets::isConsole).isEmpty()) {
            Cables.say(first, "pocket_needed");
        } else if (find(second, Pockets::isConsole).isEmpty()) {
            Cables.say(first, "pocket_other_needed");
        } else if (linkOf(second) != null) {
            Cables.say(first, "port_taken");
        } else {
            Link link = new Link(first, second);
            LINKS.add(link);
            click(first, 1.3F);
            Cables.say(first, "pocket_connected");
            Cables.say(second, "pocket_connected");
            show(link);
            arrange(link);
        }
    }

    private static void unplug(Link link) {
        if (link != null && LINKS.remove(link)) {
            for (ServerPlayer player : new ServerPlayer[] {link.first, link.second}) {
                if (session(player) instanceof Session session) {
                    session.held = null;
                    send(player, new PocketPayloads.Change(Mode.ALONE));
                }
                Cables.say(player, "pocket_disconnected");
            }
            click(link.first, 0.8F);
        }
    }

    /** Somebody has come or gone: whoever is there stops, until both are. */
    private static void arrange(Link link) {
        if (link == null) {
            return;
        }
        link.paired = false;
        for (ServerPlayer player : new ServerPlayer[] {link.first, link.second}) {
            if (session(player) instanceof Session session) {
                session.held = null;
                session.buttons = 0;
                send(player, new PocketPayloads.Change(Mode.HOLD));
            }
        }
    }

    private static void pair(Link link) {
        Session first = session(link.first), second = session(link.second);
        if (first != null && second != null && first.held != null && second.held != null) {
            link.paired = true;
            send(link.first, new PocketPayloads.Pair(false, second.cartridge, second.rom.id(), first.held, second.held));
            send(link.second, new PocketPayloads.Pair(true, first.cartridge, first.rom.id(), first.held, second.held));
            first.held = second.held = null;
        }
    }

    private static boolean isGood(Link link) {
        return link.first.isAlive() && link.second.isAlive() && !link.first.isRemoved() && !link.second.isRemoved() && link.first.level() == link.second.level()
                && link.first.position().closerThan(link.second.position(), CABLE)
                && !find(link.first, stack -> stack.is(Registry.LINK_CABLE.get())).isEmpty()
                && !find(link.first, Pockets::isConsole).isEmpty() && !find(link.second, Pockets::isConsole).isEmpty();
    }

    private static void show(Link link) {
        for (ServerPlayer near : link.first.serverLevel().players()) {
            if (near.position().closerThan(link.first.position(), SIGHT)) {
                send(near, new PocketPayloads.Cable(link.first.getId(), link.second.getId()));
            }
        }
    }

    private static void tick(MinecraftServer server) {
        boolean second = server.getTickCount() % SECOND == 0;
        if (second) {
            for (UUID id : List.copyOf(SESSIONS.keySet())) {
                use(server.getPlayerList().getPlayer(id), SESSIONS.get(id));
            }
        }
        for (Link link : List.copyOf(LINKS)) {
            if (!isGood(link)) {
                unplug(link);
                continue;
            }
            if (second) {
                show(link);
            }
            if (link.paired) {
                PocketPayloads.Tick tick = new PocketPayloads.Tick(session(link.first).buttons, session(link.second).buttons);
                send(link.first, tick);
                send(link.second, tick);
            }
        }
    }

    /** Once a second. */
    private static void use(ServerPlayer player, Session session) {
        ItemStack stack = player == null ? ItemStack.EMPTY : device(player, session.device);
        boolean works = stack.getItem() instanceof PocketItem item && item.hasPower(stack);
        if (works) {
            ((PocketItem) stack.getItem()).drain(stack, ((PocketItem) stack.getItem()).watts(), SECOND);
        } else if (player != null) {
            if (!stack.isEmpty()) {
                Cables.say(player, "pocket_no_cells");
            }
            send(player, new PocketPayloads.Change(Mode.CLOSE));  // and it answers with the last state
        }
    }
}
