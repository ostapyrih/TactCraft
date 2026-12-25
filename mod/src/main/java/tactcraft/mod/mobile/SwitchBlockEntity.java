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
            String kind = tower != null ? "TOWER" : block instanceof RegisterBlockEntity ? "HLR" : block instanceof ExchangeBlockEntity ? "EXCHANGE" : "OTHER";
            boolean on = tower != null ? tower.isWorking() : block instanceof RegisterBlockEntity rack ? rack.isOn()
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

    /** The subscriber behind a card; null when there is none or the register does not answer. */
    Subscriber subscriber(UUID id) {
        HomeRegister home = home();
        return home == null ? null : home.get(id);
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
    }

    private MobileSession session(String number) {
        return attached.values().stream().filter(s -> s.network() == this && s.number().equals(number)).findFirst().orElse(null);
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

    /** The player whose mobile telephone is on a channel of the trunk, or null. */
    public UUID userOn(int channel) {
        String number = hardware.subscriber(channel);
        MobileSession session = number == null ? null : session(number);
        return session == null ? null : session.playerId();
    }

    @Override
    public String find(String number) {
        HomeRegister home = home();
        if (home == null) {
            return null;
        }
        Subscriber subscriber = home.find(number);
        return subscriber == null ? "NONE" : subscriber.isBarred() ? "BARRED" : subscriber.kind() == Kind.PAGER ? "PAGER"
                : session(number) != null ? "ON" : "OFF";
    }

    @Override
    public String ring(String number, String from) {
        HomeRegister home = home();
        Subscriber subscriber = home == null ? null : home.find(number);
        if (subscriber != null && subscriber.kind() == Kind.PAGER) {
            store(from, number, "");
            return "PAGER";
        }
        MobileSession session = session(number);
        return session == null ? "ABSENT" : session.ring(from);
    }

    @Override
    public void tell(String number, News news) {
        MobileSession session = session(number);
        if (session != null) {
            session.hear(news);
        }
    }

    @Override
    public String store(String from, String to, String text) {
        HomeRegister home = home();
        String problem = home == null ? "HLR" : home.store(from, to, text);
        homeChanged();
        return problem;
    }
}
