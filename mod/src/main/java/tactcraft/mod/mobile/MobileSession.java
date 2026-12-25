package tactcraft.mod.mobile;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import tactcraft.mod.Registry;
import tactcraft.mod.network.HandsetPayload;
import tactcraft.mod.network.MobilePayload;
import tactcraft.mod.network.MobilePayload.Phase;
import tactcraft.mod.radio.Airwaves;
import tactcraft.mod.radio.CellSet;
import tactcraft.mod.radio.MobileSet;
import tactcraft.mod.telephone.Conversations;
import tactcraft.mod.walkie.Rechargeable;
import tactcraft.radio.Antenna;
import tactcraft.radio.Point;
import tactcraft.telephone.HomeRegister.Sms;
import tactcraft.telephone.HomeRegister.Subscriber;
import tactcraft.telephone.MobileSwitch.News;
import tactcraft.telephone.Tone;

/**
 * A mobile telephone that is switched on. It keeps to the strongest cell, transmits for a moment to register or to
 * pass a message, and holds a channel during a call.
 */
final class MobileSession {
    private static final double HEAD = 1.6;
    /** A signalling link that is worse than this fails, and so does a call after a while. */
    private static final double USABLE = 0.3;
    private static final int BURST = 40, PATIENCE = 100, RETRY = 100, REFUSED_RETRY = 400, RESULT_TICKS = 60, DRAIN_INTERVAL = 40;
    /** A neighbour has to be stronger by this much, dB, for this long, ticks. */
    private static final double HANDOVER_DB = 4;
    private static final int HANDOVER_TICKS = 40;
    /** So many looks in a row have to find the home network before a guest elsewhere returns to it. */
    private static final int HOMECOMING = 4;

    private enum Purpose { REGISTER, DIAL, SEND, RECEIVE }

    private final UUID id;
    private final ServerLevel level;
    private final MobileItem.Model model;
    private final MobileSet set;
    private ServerPlayer player;
    private ItemStack stack;
    private String number;

    private SwitchBlockEntity network;
    /** The centre that has the call: one's own, or that of the network from which it comes. */
    private SwitchBlockEntity centre;
    private CellSet cell;
    private int slot;
    private Phase phase = Phase.NO_NETWORK;
    /** Networks nearby that do not know this telephone. */
    private final Set<SwitchBlockEntity> refusing = new HashSet<>();
    private int phaseTicks, abroad, lost, bad, better, retry, ticks;
    private String party = "";

    private Purpose purpose;
    private int burst;
    private String to, text;

    private MobilePayload sent;
    private HandsetPayload heard = HandsetPayload.DOWN;
    private double used;

    MobileSession(ServerPlayer player, ItemStack stack, Subscription subscription) {
        this.player = player;
        this.stack = stack;
        id = subscription.id();
        number = subscription.number();
        level = player.serverLevel();
        model = ((MobileItem) stack.getItem()).model();
        set = Airwaves.of(level).openMobile(position(), Antenna.whip(model.gain, 915), model.gsm, model.watts);
    }

    UUID id() { return id; }

    UUID playerId() { return player.getUUID(); }

    ServerLevel level() { return level; }

    String number() { return number; }

    MobileItem.Model model() { return model; }

    /** Where it is registered, or null. */
    SwitchBlockEntity network() { return network; }

    /** What the player sees. */
    MobilePayload shown() { return sent; }

    private Point position() { return new Point(player.getX(), player.getY() + HEAD, player.getZ()); }

    private void enter(Phase next) {
        phase = next;
        phaseTicks = 0;
    }

    // ---- The radio channel ----

    private static Towers.Tower tower(CellSet cell) { return (Towers.Tower) cell.owner(); }

    private boolean take(CellSet next) {
        int free = next.take();
        if (free < 0) {
            return false;
        }
        CellSet before = cell;
        int slotBefore = slot;
        cell = next;
        slot = free;
        set.use(next, free);
        if (before != null) {
            before.free(slotBefore);
        }
        bad = 0;
        return true;
    }

    private void release() {
        if (cell != null) {
            set.use(null, 0);
            cell.free(slot);
            cell = null;
        }
    }

    private SwitchBlockEntity networkOf(CellSet cell) { return tower(cell).serves(cell) ? tower(cell).network(level) : null; }

    /** The strongest cell of the home network, or null. */
    private CellSet home() {
        return set.seen().stream().map(MobileSet.Seen::cell).filter(c -> networkOf(c) != null && networkOf(c).isOn() && networkOf(c).isHome(id))
                .findFirst().orElse(null);
    }

    /** The strongest cell of the network. Without one: of the home network, or of any. Networks that refused it come last. */
    private CellSet strongest() {
        CellSet home = network == null ? home() : null;
        if (home != null && !refusing.contains(networkOf(home))) {
            return home;
        }
        CellSet last = null;
        for (MobileSet.Seen seen : set.seen()) {
            SwitchBlockEntity its = networkOf(seen.cell());
            if (its != null && (network == null ? !refusing.contains(its) : its == network)) {
                return seen.cell();
            }
            if (its != null && network == null && last == null) {
                last = seen.cell();
            }
        }
        return last;
    }

    private boolean transmit(Purpose why) {
        CellSet next = strongest();
        if (cell == null && (next == null || !take(next))) {
            return false;
        }
        purpose = why;
        burst = 0;
        return true;
    }

    private void burst() {
        burst++;
        boolean good = burst >= BURST / 2 && set.isMeasured() && set.quality() >= USABLE;
        if (!good && burst < BURST) {
            return;
        }
        Purpose what = purpose;
        purpose = null;
        if (what != Purpose.DIAL || !good) {
            release();
        }
        switch (what) {
            case REGISTER -> {
                retry = RETRY;
                if (good) {
                    register();
                }
            }
            case DIAL -> {
                if (!good || network == null) {
                    finish(Phase.LOST);
                } else if (!network.hardware().dial(number, to)) {
                    finish(Phase.BUSY);
                } else {
                    centre = network;
                }
            }
            case SEND -> say(good && network != null && network.hardware().message(number, to, text) ? "sms_sent" : "sms_failed");
            case RECEIVE -> {
                if (good) {
                    receive();
                }
            }
        }
    }

    // ---- The network ----

    private void register() {
        CellSet best = strongest();
        SwitchBlockEntity found = best == null ? null : tower(best).network(level);
        if (found == null || !found.hasRegister()) {
            return;
        }
        Subscriber subscriber = found.subscriber(id);
        if (subscriber == null || subscriber.isBarred()) {
            refusing.add(found);
            CellSet next = strongest();
            if (next == null || refusing.contains(tower(next).network(level))) {
                refusing.clear();  // all have refused: start again later
                retry = REFUSED_RETRY;
            }
            enter(Phase.NOT_ALLOWED);
            return;
        }
        network = found;
        refusing.clear();
        lost = 0;
        network.attach(id, this);
        setNumber(subscriber.number());
        enter(Phase.READY);
    }

    private void setNumber(String next) {
        if (!next.equals(number)) {
            number = next;
            stack.set(Registry.SUBSCRIPTION.get(), new Subscription(id, next));
        }
    }

    private void detach(Phase next) {
        if (network != null) {
            SwitchBlockEntity before = network;
            leaveCall();
            before.detach(this);
            network = null;
        }
        if (phase.isCall()) {
            finish(next);
        } else {
            enter(next);
        }
    }

    private void leaveCall() {
        if (centre != null) {
            centre.hardware().hangUp(number);
            centre = null;
        }
    }

    private void search() {
        if (retry > 0) {
            retry--;
            return;
        }
        if (purpose != null) {
            return;
        }
        if (strongest() == null) {
            enter(Phase.NO_NETWORK);
            retry = 10;
        } else if (!model.canCall()) {
            retry = RETRY;
            register();
        } else {
            retry = RETRY;
            if (phase != Phase.NOT_ALLOWED) {
                enter(Phase.REGISTERING);
            }
            transmit(Purpose.REGISTER);
        }
    }

    private void stay() {
        network.use();
        if (!network.isOn() || network.isRemoved()) {
            detach(Phase.NO_NETWORK);
            return;
        }
        if (ticks % 10 != 0) {
            return;
        }
        lost = strongest() != null ? 0 : lost + 10;
        if (lost > PATIENCE) {
            detach(Phase.NO_NETWORK);
            return;
        }
        if (phase == Phase.READY && network.hasRegister()) {
            Subscriber subscriber = network.subscriber(id);
            if (subscriber == null || subscriber.isBarred()) {
                detach(Phase.NOT_ALLOWED);
                retry = REFUSED_RETRY;
                return;
            }
            setNumber(subscriber.number());
            if (network.isHome(id) || home() == null) {
                abroad = 0;
            } else if (purpose == null && ++abroad > HOMECOMING) {
                abroad = 0;
                detach(Phase.REGISTERING);
                retry = 0;
                return;
            }
            if (purpose == null && !subscriber.waiting().isEmpty() && ticks % 40 == 0) {
                if (model.canCall()) {
                    transmit(Purpose.RECEIVE);
                } else {
                    receive();
                }
            }
        }
    }

    private void receive() {
        Subscriber subscriber = network == null ? null : network.subscriber(id);
        if (subscriber == null || subscriber.waiting().isEmpty()) {
            return;
        }
        Sms sms = subscriber.waiting().getFirst();
        network.received(subscriber);
        MobileItem.remember(stack, MobileItem.memory(stack).received(sms.from(), sms.text()));
        play(Registry.SOUND_MOBILE_SMS.get());
        say("sms_received");
    }

    private void say(String key) { tactcraft.mod.block.Cables.say(player, key); }

    private void play(SoundEvent sound) { level.playSound(null, player.getX(), player.getY() + 1, player.getZ(), sound, SoundSource.PLAYERS, 0.6F, 1); }

    // ---- What the player does ----

    void dial(String digits) {
        if (phase.isOver()) {
            enter(Phase.READY);
        }
        if (phase != Phase.READY || network == null || digits.isEmpty()) {
            return;
        }
        party = digits;
        to = digits;
        if (purpose == null && transmit(Purpose.DIAL)) {
            enter(Phase.CALLING);
        } else {
            finish(Phase.NO_CHANNEL);
        }
    }

    void answer() {
        if (phase == Phase.INCOMING && centre != null) {
            centre.hardware().answer(number);
        }
    }

    void hangUp() {
        if (phase.isCall()) {
            leaveCall();
            finish(Phase.ENDED);
        } else if (phase.isOver()) {
            enter(network == null ? Phase.NO_NETWORK : Phase.READY);
        }
    }

    void send(String receiver, String message) {
        to = receiver;
        text = message;
        if (!model.isGsm() || phase != Phase.READY || purpose != null || !transmit(Purpose.SEND)) {
            say("sms_failed");
        }
    }

    // ---- What the network does ----

    /** Somebody calls. Returns null, or why it does not ring. */
    String ring(String from, SwitchBlockEntity caller) {
        if (phase.isCall() || !model.canCall()) {
            return "BUSY";
        }
        CellSet next = strongest();
        purpose = null;
        if (cell == null && (next == null || !take(next))) {
            return next == null ? "ABSENT" : "CELL";
        }
        party = from.startsWith("T") ? from.substring(1) : from;
        centre = caller;
        enter(Phase.INCOMING);
        return null;
    }

    void hear(News news) {
        switch (news) {
            case RINGING -> enter(Phase.RINGING);
            case TALKING -> enter(Phase.TALKING);
            case BUSY -> finish(Phase.BUSY);
            case ERROR -> finish(Phase.ERROR);
            case ABSENT -> finish(Phase.ABSENT);
            case PAGED -> finish(Phase.PAGED);
            case END -> finish(Phase.ENDED);
        }
    }

    private void finish(Phase result) {
        if (phase == Phase.TALKING) {
            Conversations.end(player.getUUID());
        }
        purpose = null;
        centre = null;
        set.say(null, null);
        release();
        if (phase.isCall() || phase == Phase.READY) {
            enter(result);
        }
    }

    // ---- Work ----

    private void call() {
        if (!set.isMeasured()) {
            bad++;
        } else {
            bad = set.quality() < USABLE ? bad + 1 : 0;
        }
        if (centre != null && (centre.isRemoved() || !centre.isOn())) {
            centre = null;
            finish(Phase.LOST);
            return;
        }
        if (bad > PATIENCE || !tower(cell).serves(cell)) {
            SwitchBlockEntity its = centre;
            finish(Phase.LOST);
            if (its != null) {
                its.hardware().hangUp(number);
            }
            return;
        }
        if (phase == Phase.TALKING) {
            UUID other = centre == null ? null : centre.partner(number);
            set.say(player.getUUID(), other);
            if (other == null) {
                Conversations.end(player.getUUID());
            } else {
                Conversations.join(player.getUUID(), other);
                Conversations.quality(player.getUUID(), set.isMeasured() ? set.quality() : 1);
            }
        }
        CellSet best = strongest();
        double here = Double.NEGATIVE_INFINITY, there = 0;
        for (MobileSet.Seen seen : set.seen()) {
            here = seen.cell() == cell ? seen.dbm() : here;
            there = seen.cell() == best ? seen.dbm() : there;
        }
        better = best != null && best != cell && there > here + HANDOVER_DB ? better + 1 : 0;
        if (better > HANDOVER_TICKS) {
            better = 0;
            take(best);
        }
    }

    void tick(ServerPlayer owner, ItemStack current) {
        player = owner;
        stack = current;
        ticks++;
        phaseTicks++;
        set.move(position());
        if (network == null) {
            search();
        } else {
            stay();
        }
        if (purpose != null) {
            burst();
        } else if (phase.isCall() && cell != null && network != null) {
            call();
        }
        if (phase.isOver() && phaseTicks > RESULT_TICKS) {
            enter(network == null ? Phase.NO_NETWORK : Phase.READY);
        }
        if (phase == Phase.INCOMING && phaseTicks % 40 == 1) {
            play(Registry.SOUND_MOBILE_RING.get());
        }
        show();
        drain();
    }

    private int bars() {
        var seen = set.seen();
        return seen.isEmpty() ? 0 : (int) Math.clamp((seen.getFirst().dbm() + 108) / 8 + 1, 1, 5);
    }

    private void show() {
        MobilePayload state = new MobilePayload(id, phase, bars(), network == null ? "" : network.name() + (network.isHome(id) ? "" : " R"),
                phase.isCall() || phase.isOver() ? party : "");
        if (!state.equals(sent)) {
            sent = state;
            send(state);
        }
        Tone tone = switch (phase) {
            case RINGING -> Tone.RINGING;
            case BUSY, ENDED, LOST, NO_CHANNEL -> Tone.BUSY;
            case ERROR, ABSENT -> Tone.ERROR;
            default -> Tone.OFF;
        };
        HandsetPayload sound = tone == Tone.OFF ? HandsetPayload.DOWN : new HandsetPayload(true, tone, HandsetPayload.NO_KEY);
        if (!sound.equals(heard)) {
            heard = sound;
            if (player.connection.hasChannel(HandsetPayload.TYPE)) {
                PacketDistributor.sendToPlayer(player, sound);
            }
        }
    }

    private void send(MobilePayload state) {
        if (player.connection.hasChannel(MobilePayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, state);
        }
    }

    private void drain() {
        used += (cell != null ? model.talkWatts() : model.standbyWatts) / 72_000;
        if (ticks % DRAIN_INTERVAL == 0) {
            Rechargeable.drain(stack, used, DRAIN_INTERVAL);
            used = 0;
        }
    }

    /** It was switched off, or the player is gone. */
    void close() {
        if (phase == Phase.TALKING) {
            Conversations.end(player.getUUID());
        }
        leaveCall();
        if (network != null) {
            network.detach(this);
            network = null;
        }
        release();
        set.close();
        send(MobilePayload.off(id));
        if (heard != HandsetPayload.DOWN && player.connection.hasChannel(HandsetPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, HandsetPayload.DOWN);
        }
    }
}
