package tactcraft.mod.walkie;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import tactcraft.mod.network.RadioPayload;
import tactcraft.mod.radio.Airwaves;
import tactcraft.mod.radio.Airwaves.Heard;
import tactcraft.radio.Point;

/** The walkie-talkies that players carry. A player can listen to one set of each band; the one in hand comes first. */
public final class Walkies {
    private static final double STANDBY_WATTS = 0.4, SPEAKER_WATTS = 0.8;
    /** The transmitter is about 45 percent efficient. */
    private static final double TRANSMITTER_LOSS = 2.2;
    /** The battery is written to the item only this often, ticks: every change is sent to the client. */
    private static final int DRAIN_INTERVAL = 40;
    private static final double HEAD = 1.6;

    /**
     * Somebody who hears what a speaker says.
     *
     * @param station the base station that plays it, or null for a radio of their own
     */
    public record Listener(UUID player, Band band, BlockPos station) {
        Listener(ServerPlayer player, Band band) { this(player.getUUID(), band, null); }
    }

    /** Those that the base stations have added during this tick. */
    private static final Map<UUID, List<Listener>> COMING = new HashMap<>();

    private static final Map<UUID, Map<Band, Set>> SETS = new HashMap<>();
    /** By speaker. Replaced as a whole, because the threads of the voice chat read it. */
    private static volatile Map<UUID, List<Listener>> listeners = Map.of();

    private Walkies() { }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> tick(event.getServer().getPlayerList().getPlayers()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
            SETS.clear();
            listeners = Map.of();
        });
    }

    /** Lets a player hear a speaker for this tick. */
    public static void play(UUID speaker, Listener listener) { COMING.computeIfAbsent(speaker, id -> new ArrayList<>()).add(listener); }

    /** Whose radios play the voice of this player now. */
    public static List<Listener> listeners(UUID speaker) { return listeners.getOrDefault(speaker, List.of()); }

    /** What a radio of this player shows and plays, or null when it is off. */
    public static RadioPayload state(ServerPlayer player, Band band) {
        Set set = SETS.getOrDefault(player.getUUID(), Map.of()).get(band);
        return set == null ? null : set.sent;
    }

    private static void tick(List<ServerPlayer> players) {
        Map<UUID, List<Listener>> now = new HashMap<>(COMING);
        COMING.clear();
        for (ServerPlayer player : players) {
            Map<Band, ItemStack> stacks = carried(player);
            Map<Band, Set> sets = SETS.get(player.getUUID());
            if (stacks.isEmpty() && sets == null) {
                continue;
            }
            if (sets == null) {
                sets = new EnumMap<>(Band.class);
                SETS.put(player.getUUID(), sets);
            }
            sets.entrySet().removeIf(entry -> {
                Set set = entry.getValue();
                boolean gone = !stacks.containsKey(entry.getKey()) || set.level != player.serverLevel();
                if (gone) {
                    set.radio.close();
                    if (!stacks.containsKey(entry.getKey())) {
                        send(player, RadioPayload.off(entry.getKey()));
                    }
                }
                return gone;
            });
            for (var entry : stacks.entrySet()) {
                sets.computeIfAbsent(entry.getKey(), band -> new Set(player, band, entry.getValue())).tick(player, entry.getValue(), now);
            }
            if (sets.isEmpty()) {
                SETS.remove(player.getUUID());
            }
        }
        if (SETS.size() > 0) {  // players who left
            SETS.entrySet().removeIf(entry -> {
                boolean gone = players.stream().noneMatch(p -> p.getUUID().equals(entry.getKey()));
                if (gone) {
                    entry.getValue().values().forEach(set -> set.radio.close());
                }
                return gone;
            });
        }
        listeners = now;
    }

    /** What a signal meter shows, 0 to 9. */
    public static int meter(Heard heard) { return Math.clamp(Math.round(heard.aboveNoise() / 6), 0, 9); }

    private static void send(ServerPlayer player, RadioPayload state) {
        if (player.connection.hasChannel(RadioPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, state);
        }
    }

    /** The set that counts in each band, if it is on and has power. */
    private static Map<Band, ItemStack> carried(ServerPlayer player) {
        Map<Band, ItemStack> stacks = new EnumMap<>(Band.class);
        if (!player.isAlive() || player.isSpectator()) {
            return stacks;
        }
        add(stacks, player.getUseItem());
        add(stacks, player.getMainHandItem());
        add(stacks, player.getOffhandItem());
        Inventory inventory = player.getInventory();
        for (ItemStack stack : inventory.items) {
            add(stacks, stack);
        }
        return stacks;
    }

    private static void add(Map<Band, ItemStack> stacks, ItemStack stack) {
        if (stack.getItem() instanceof WalkieItem item && !stacks.containsKey(item.band())
                && item.settings(stack).on() && WalkieItem.charge(stack) > 0) {
            stacks.put(item.band(), stack);
        }
    }

    private static final class Set {
        private final Band band;
        private final ServerLevel level;
        private final Airwaves.VoiceSet radio;
        private double mhz, talkMhz;
        private RadioPayload sent;
        private ItemStack stack = ItemStack.EMPTY;
        private double used;
        private int ticks;

        Set(ServerPlayer player, Band band, ItemStack stack) {
            this.band = band;
            level = player.serverLevel();
            WalkieSettings settings = ((WalkieItem) stack.getItem()).settings(stack);
            mhz = band.mhz(settings.channel());
            talkMhz = settings.talkMhz(band);
            radio = Airwaves.of(level).openVoice(position(player), band.antenna(), band.mode(), mhz, talkMhz, band.watts());
            radio.say(player.getUUID(), 1);
        }

        private static Point position(ServerPlayer player) { return new Point(player.getX(), player.getY() + HEAD, player.getZ()); }

        void tick(ServerPlayer player, ItemStack current, Map<UUID, List<Listener>> listeners) {
            WalkieSettings settings = ((WalkieItem) current.getItem()).settings(current);
            if (stack != current) {
                stack = current;  // what the other one used is forgotten, which is at most two seconds of it
                used = 0;
            }
            radio.move(position(player));
            if (band.mhz(settings.channel()) != mhz || settings.talkMhz(band) != talkMhz) {
                mhz = band.mhz(settings.channel());
                talkMhz = settings.talkMhz(band);
                radio.tune(mhz, talkMhz);
            }
            boolean talking = player.isUsingItem() && player.getUseItem() == current;
            radio.key(talking);
            Heard heard = radio.heard();
            // One's own voice from the set in the other pocket would only howl.
            boolean open = !talking && settings.opensAt(heard.aboveNoise()) && !player.getUUID().equals(heard.speaker());
            if (open && heard.speaker() != null && heard.quality() > 0.02) {
                listeners.computeIfAbsent(heard.speaker(), id -> new ArrayList<>()).add(new Listener(player, band));
            }
            int quality = open ? (int) Math.round(heard.quality() * 20) * 5 : 0;
            int meter = talking ? 0 : meter(heard);
            RadioPayload state = new RadioPayload(band, true, talking, open, open && heard.tones(), quality, meter, settings.volume());
            if (!state.equals(sent)) {
                sent = state;
                send(player, state);
            }
            drain((talking ? band.watts() * TRANSMITTER_LOSS : open ? SPEAKER_WATTS : STANDBY_WATTS) / 72_000);
        }

        private void drain(double wattHours) {
            used += wattHours;
            if (++ticks % DRAIN_INTERVAL == 0) {
                Rechargeable.drain(stack, used, DRAIN_INTERVAL);
                used = 0;
            }
        }
    }
}
