package tactcraft.mod.mobile;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import tactcraft.mod.Registry;
import tactcraft.mod.network.MobileActionPayload;
import tactcraft.mod.network.MobilePayload;
import tactcraft.mod.walkie.Rechargeable;

/** The mobile telephones and pagers that players carry. */
public final class Mobiles {
    /** More than that would only cost the server time. */
    private static final int MOST_PER_PLAYER = 3;

    /** By subscription. */
    private static final Map<UUID, MobileSession> SESSIONS = new HashMap<>();

    private Mobiles() { }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> tick(event.getServer().getPlayerList().getPlayers()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> SESSIONS.clear());
    }

    /** The telephone with this subscription when it is on, or null. */
    static MobileSession session(ItemStack stack) {
        Subscription subscription = stack.get(Registry.SUBSCRIPTION.get());
        return subscription == null ? null : SESSIONS.get(subscription.id());
    }

    /** What a telephone shows. */
    public static MobilePayload state(ItemStack stack) {
        MobileSession session = session(stack);
        return session == null || session.shown() == null ? MobilePayload.off(new UUID(0, 0)) : session.shown();
    }

    private record Carried(ServerPlayer player, ItemStack stack, Subscription subscription) { }

    private static void add(Map<UUID, Carried> found, ServerPlayer player, ItemStack stack) {
        Subscription subscription = stack.getItem() instanceof MobileItem ? stack.get(Registry.SUBSCRIPTION.get()) : null;
        if (subscription != null && MobileItem.memory(stack).on() && Rechargeable.charge(stack) > 0
                && found.values().stream().filter(c -> c.player == player).count() < MOST_PER_PLAYER) {
            found.putIfAbsent(subscription.id(), new Carried(player, stack, subscription));
        }
    }

    private static void tick(List<ServerPlayer> players) {
        Map<UUID, Carried> found = new HashMap<>();
        for (ServerPlayer player : players) {
            if (player.isAlive() && !player.isSpectator()) {
                add(found, player, player.getMainHandItem());
                add(found, player, player.getOffhandItem());
                player.getInventory().items.forEach(stack -> add(found, player, stack));
            }
        }
        for (Iterator<MobileSession> i = SESSIONS.values().iterator(); i.hasNext();) {
            MobileSession session = i.next();
            Carried now = found.get(session.id());
            if (now == null || now.player.serverLevel() != session.level() || !now.player.getUUID().equals(session.playerId())
                    || ((MobileItem) now.stack.getItem()).model() != session.model()) {
                i.remove();
                session.close();
            }
        }
        for (Carried now : found.values()) {
            SESSIONS.computeIfAbsent(now.subscription.id(), id -> new MobileSession(now.player, now.stack, now.subscription)).tick(now.player, now.stack);
        }
    }

    private static int index(String text) { return text.matches("[0-9]{1,2}") ? Integer.parseInt(text) : -1; }

    /** What a player does with the telephone in a hand. */
    public static void act(Player player, MobileActionPayload action) {
        ItemStack stack = player.getItemInHand(action.offHand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        if (!(stack.getItem() instanceof MobileItem) || player.isSpectator()) {
            return;
        }
        Memory memory = MobileItem.memory(stack);
        MobileSession session = session(stack);
        boolean number = action.number().matches("[0-9*#]{1," + Memory.LONGEST_NUMBER + "}");
        String text = action.text().strip();
        switch (action.action()) {
            case POWER -> MobileItem.remember(stack, memory.switched(!memory.on()));
            case READ -> MobileItem.remember(stack, memory.read(index(action.number())));
            case DELETE -> MobileItem.remember(stack, memory.withoutText(index(action.number())));
            case FORGET -> MobileItem.remember(stack, memory.withoutName(index(action.number())));
            case SAVE -> {
                if (number && !text.isEmpty() && text.length() <= Memory.LONGEST_NAME) {
                    MobileItem.remember(stack, memory.named(text, action.number()));
                }
            }
            case DIAL, SEND, ANSWER, HANG_UP -> {
                if (session == null) {
                    return;
                }
                switch (action.action()) {
                    case DIAL -> {
                        if (number) {
                            session.dial(action.number());
                        }
                    }
                    case SEND -> {
                        if (number && !text.isEmpty() && text.length() <= MobileActionPayload.limit(text)) {
                            session.send(action.number(), text);
                        }
                    }
                    case ANSWER -> session.answer();
                    default -> session.hangUp();
                }
            }
        }
    }
}
