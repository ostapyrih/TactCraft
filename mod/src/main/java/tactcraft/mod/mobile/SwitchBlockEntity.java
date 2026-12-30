package tactcraft.mod.mobile;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import tactcraft.mod.Registry;
import tactcraft.mod.telephone.ExchangeBlockEntity;
import tactcraft.mod.telephone.Lines;
import tactcraft.telephone.Exchange;
import tactcraft.telephone.HomeRegister;
import tactcraft.telephone.HomeRegister.Kind;
import tactcraft.telephone.HomeRegister.Subscriber;
import tactcraft.telephone.MobileSwitch;
import tactcraft.telephone.Modem;
import tactcraft.telephone.MobileSwitch.News;

/** The rack with the switching centre: joins a {@link MobileSwitch} with towers, home register, exchange and telephones. */
public final class SwitchBlockEntity extends RackBlockEntity implements MobileSwitch.Network {
    private static final int TRUNKS = 16, USE_TICKS = 40;

    private final MobileSwitch hardware = new MobileSwitch(this);
    /** The telephones that are registered here. */
    private final Map<UUID, MobileSession> attached = new HashMap<>();
    private List<String> reported = List.of();
    private int inUse;

    public SwitchBlockEntity(BlockPos pos, BlockState state) { super(Registry.MOBILE_SWITCH_ENTITY.get(), pos, state, TRUNKS); }

    public MobileSwitch hardware() { return hardware; }

    @Override
    double load() { return 350 + 15 * hardware.calls(); }

    // ---- What is connected ----

    private boolean isUp(Peer peer) { return level.isLoaded(peer.pos()) && Dishes.areUp(level, peer.dishes()); }

    private HomeRegister home() {
        for (Peer peer : peers.values()) {
            if (isUp(peer) && level.getBlockEntity(peer.pos()) instanceof RegisterBlockEntity rack && rack.isOn()) {
                return rack.home();
            }
        }
        return null;
    }

    /** Switching centres that a trunk joins with this one, when both operators have agreed. */
    private List<SwitchBlockEntity> partners() {
        HomeRegister home = home();
        List<SwitchBlockEntity> found = new ArrayList<>();
        for (Peer peer : home == null || home.partners().isEmpty() ? List.<Peer>of() : peers.values()) {
            if (isUp(peer) && level.getBlockEntity(peer.pos()) instanceof SwitchBlockEntity other && other.isOn()) {
                HomeRegister its = other.home();
                if (its != null && home.partners().contains(its.name()) && its.partners().contains(home.name())) {
                    found.add(other);
                }
            }
        }
        return found;
    }

    /** The centre whose register has this number, or null. Numbers of the own network come first. */
    private SwitchBlockEntity homeOf(String number) {
        HomeRegister home = home();
        if (home == null || home.find(number) != null) {
            return home == null ? null : this;
        }
        return partners().stream().filter(other -> other.home().find(number) != null).findFirst().orElse(null);
    }

    boolean isHome(UUID id) {
        HomeRegister home = home();
        return home != null && home.get(id) != null;
    }

    private void homeChanged() {
        for (Peer peer : peers.values()) {
            if (level.isLoaded(peer.pos()) && level.getBlockEntity(peer.pos()) instanceof RegisterBlockEntity rack) {
                rack.setChanged();
            }
        }
    }

    private ExchangeBlockEntity exchangeBlock() {
        for (Peer peer : peers.values()) {
            if (isUp(peer) && level.getBlockEntity(peer.pos()) instanceof ExchangeBlockEntity exchange && exchange.isOn()) {
                return exchange;
            }
        }
        return null;
    }

    @Override
    public Exchange exchange() {
        ExchangeBlockEntity block = exchangeBlock();
        return block == null ? null : block.hardware();
    }

    @Override
    public List<String> status() {
        List<String> lines = new ArrayList<>();
        Towers towers = Towers.of((ServerLevel) level);
        peers.forEach((port, peer) -> {
            Towers.Tower tower = towers.get(peer.pos());
            boolean loaded = level.isLoaded(peer.pos());
            Object block = loaded ? level.getBlockEntity(peer.pos()) : null;
            String kind = tower != null ? "TOWER" : block instanceof RegisterBlockEntity ? "HLR" : block instanceof ExchangeBlockEntity ? "EXCHANGE"
                    : block instanceof SwitchBlockEntity ? "MSC" : "OTHER";
            boolean on = tower != null ? tower.isWorking() : block instanceof RackBlockEntity rack ? rack.isOn()
                    : block instanceof ExchangeBlockEntity exchange && exchange.isOn();
            lines.add("LINK " + (port + 1) + " " + kind + (!on || !Dishes.areUp(level, peer.dishes()) ? " OFF"
                    : tower != null && tower.isOnBattery() || block instanceof RackBlockEntity rack && rack.isOnBattery() ? " BATTERY" : " ON"));
        });
        return lines;
    }

    // ---- Work ----

    @Override
    protected void receive(byte[] characters) { hardware.receive(characters); }

    @Override
    void switched(boolean on) {
        reported = List.of();
        if (on) {
            hardware.start();
        } else {
            hardware.trunkLost();
        }
    }

    /** Some telephone needs the network: keeps it running, although nobody is near. */
    void use() { inUse = USE_TICKS; }

    private void wakeRegister() {
        for (Peer peer : peers.values()) {
            if (level.isLoaded(peer.pos()) && level.getBlockEntity(peer.pos()) instanceof RegisterBlockEntity) {
                Lines.wake(level, peer.pos());
            }
        }
    }

    @Override
    void work() {
        attached.values().removeIf(session -> session.network() != this);
        if (inUse > 0) {
            inUse--;
            Towers towers = Towers.of((ServerLevel) level);
            for (Peer peer : peers.values()) {
                if (towers.get(peer.pos()) == null) {
                    Lines.wake(level, peer.pos());
                }
                if (level.isLoaded(peer.pos()) && level.getBlockEntity(peer.pos()) instanceof SwitchBlockEntity other) {
                    other.wakeRegister();
                }
            }
            if (cable(0) != null) {
                Lines.wake(level, cable(0).pos());
            }
        }
        if (isCheckTime(this)) {
            List<String> now = status();
            for (String line : now) {
                if (!reported.contains(line)) {
                    hardware.say(line);
                }
            }
            reported = now;
            if (hardware.calls() > 0 && exchangeBlock() == null) {
                hardware.trunkLost();
            }
        }
        hardware.tick();
        send(hardware.takeOutput());
    }

    @Override
    Component describe() {
        Component state = Component.translatable("message.tactcraft." + (home() == null ? "switch_no_register" : cable(0) == null ? "switch_no_computer"
                : "switch_status"), peers.size(), attached.size(), hardware.calls());
        return state;
    }

    // ---- Telephones ----

    /**
     * The subscriber behind a card, of this network or a partner; null when there is none or the register does not answer.
     * A guest whose number somebody here has already cannot be told apart and stays out.
     */
    Subscriber subscriber(UUID id) {
        HomeRegister home = home();
        if (home == null || home.get(id) != null) {
            return home == null ? null : home.get(id);
        }
        for (SwitchBlockEntity other : partners()) {
            Subscriber guest = other.home().get(id);
            if (guest != null) {
                return homeOf(guest.number()) == other ? guest : null;
            }
        }
        return null;
    }

    boolean hasRegister() { return home() != null; }

    String name() {
        HomeRegister home = home();
        return home == null ? "" : home.name();
    }

    void attach(UUID id, MobileSession session) { attached.put(id, session); }

    /** A telephone went off or out of reach. */
    void detach(MobileSession session) {
        hardware.hangUp(session.number());
        attached.values().remove(session);
    }

    void received(Subscriber subscriber) {
        subscriber.waiting().removeFirst();
        homeChanged();
        partners().forEach(SwitchBlockEntity::homeChanged);
    }

    private MobileSession session(String number) {
        SwitchBlockEntity its = homeOf(number);
        if (its == null) {
            return null;
        }
        UUID id = its.home().find(number).id();
        MobileSession here = attached.get(id);
        if (here != null && here.network() == this) {
            return here;
        }
        for (SwitchBlockEntity other : partners()) {
            MobileSession there = other.attached.get(id);
            if (there != null && there.network() == other) {
                return there;
            }
        }
        return null;
    }

    /** The player that a mobile telephone talks to, or null. */
    UUID partner(String number) {
        String peer = hardware.peer(number);
        if (peer == null) {
            return null;
        }
        if (peer.startsWith("T")) {
            ExchangeBlockEntity exchange = exchangeBlock();
            return exchange == null ? null : exchange.userOn(Integer.parseInt(peer.substring(1)) - 1);
        }
        MobileSession other = session(peer);
        return other == null ? null : other.playerId();
    }

    /** The modem that a mobile telephone talks to, or null. */
    Modem peerModem(String number) {
        String peer = hardware.peer(number);
        if (peer != null && peer.startsWith("T")) {
            ExchangeBlockEntity exchange = exchangeBlock();
            return exchange == null ? null : exchange.modemOn(Integer.parseInt(peer.substring(1)) - 1);
        }
        MobileSession other = peer == null ? null : session(peer);
        return other == null ? null : other.modem();
    }

    /** The modem at the mobile telephone on a channel of the trunk, or null. */
    public Modem modemOn(int channel) {
        String number = hardware.subscriber(channel);
        MobileSession session = number == null ? null : session(number);
        return session == null ? null : session.modem();
    }

    /** The player whose mobile telephone is on a channel of the trunk, or null. */
    public UUID userOn(int channel) {
        String number = hardware.subscriber(channel);
        MobileSession session = number == null ? null : session(number);
        return session == null ? null : session.playerId();
    }

    @Override
    public String find(String number) {
        if (home() == null) {
            return null;
        }
        SwitchBlockEntity its = homeOf(number);
        Subscriber subscriber = its == null ? null : its.home().find(number);
        return subscriber == null ? "NONE" : subscriber.isBarred() ? "BARRED" : subscriber.kind() == Kind.PAGER ? "PAGER"
                : session(number) != null ? "ON" : "OFF";
    }

    @Override
    public String ring(String number, String from) {
        SwitchBlockEntity its = homeOf(number);
        Subscriber subscriber = its == null ? null : its.home().find(number);
        if (subscriber != null && subscriber.kind() == Kind.PAGER) {
            store(from, number, "");
            return "PAGER";
        }
        MobileSession session = session(number);
        return session == null ? "ABSENT" : session.ring(from, this);
    }

    @Override
    public void tell(String number, News news) {
        MobileSession session = session(number);
        if (session != null) {
            session.hear(news);
        }
    }

    private UUID subscriberId(String number) {
        SwitchBlockEntity its = homeOf(number);
        Subscriber subscriber = its == null ? null : its.home().find(number);
        return subscriber == null ? null : subscriber.id();
    }

    @Override
    public String store(String from, String to, String text) {
        HomeRegister home = home();
        SwitchBlockEntity its = homeOf(to);
        String problem = home == null ? "HLR" : (its == null ? home : its.home()).store(subscriberId(from), from, to, text);
        (its == null ? this : its).homeChanged();
        return problem;
    }
}
