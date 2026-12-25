package tactcraft.mod.telephone;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import tactcraft.mod.Config;
import tactcraft.mod.mobile.DishBlockEntity;
import tactcraft.mod.block.Cables;

/**
 * Telephone cables. A line is a chain of them from a telephone or modem over poles and boxes to an exchange.
 * It is followed only when a cable comes or goes; then both ends know each other, however far they are apart.
 * Everything here runs on the server.
 */
public final class Lines {
    /** Real spans are about as long, and this is what is still drawn well. */
    static final int LENGTH = 64;
    /** Cables in a chain, against broken saves. */
    private static final int MOST_CABLES = 1000;
    private static final int TICKET_TICKS = 200, WAKE_INTERVAL = 100;
    private static final TicketType<BlockPos> TICKET = TicketType.create("tactcraft_telephone", Comparator.comparing((BlockPos p) -> (Vec3i) p), TICKET_TICKS);

    /** The end of a line. */
    private record Terminal(WirePoint point, int port, int core, List<BlockPos> dishes) { }

    private Lines() { }

    /** Keeps an exchange running, although nobody is near it. Call it every tick while somebody needs it. */
    public static void wake(Level level, BlockPos exchange) {
        if (exchange != null && level instanceof ServerLevel server && level.getGameTime() % WAKE_INTERVAL == 0
                && Config.TELEPHONES_LOAD_CHUNKS.get()) {
            server.getChunkSource().addRegionTicket(TICKET, new ChunkPos(exchange), 3, exchange);
        }
    }

    // ---- Following a line. It may load chunks on the way. ----

    private static WirePoint far(WirePoint point, int port) {
        Wires.Cable cable = point.wires().get(port);
        if (cable == null || !(point.getLevel().getBlockEntity(cable.pos()) instanceof WirePoint far)) {
            return null;
        }
        Wires.Cable back = far.wires().get(cable.port());
        return back != null && back.pos().equals(point.getBlockPos()) && back.port() == port ? far : null;
    }

    /** Where a core ends when one goes into a point through a port, or null when it is open. */
    private static Terminal end(WirePoint point, int port, int core) {
        List<BlockPos> dishes = new ArrayList<>();
        for (int i = 0; i < MOST_CABLES; i++) {
            if (point.isTerminal()) {
                return new Terminal(point, port, core, dishes);
            }
            if (point instanceof DishBlockEntity) {
                dishes.add(point.getBlockPos());
            }
            WirePoint.Core on = point.through(port, core);
            WirePoint next = on == null ? null : far(point, on.port());
            if (next == null) {
                return null;
            }
            port = point.wires().get(on.port()).port();
            core = on.core();
            point = next;
        }
        return null;
    }

    /** What a line reaches through a port, or null when it is open. */
    static WirePoint terminal(WirePoint point, int port) {
        WirePoint next = far(point, port);
        Terminal end = next == null ? null : end(next, point.wires().get(port).port(), 0);
        return end == null ? null : end.point;
    }

    private static void join(Terminal a, Terminal b) {
        if (a == null || b == null) {
            return;
        }
        if (a.point instanceof LineDevice device && b.point instanceof ExchangeBlockEntity exchange) {
            exchange.setDevice(b.port + b.core, device.getBlockPos());
            device.link().set(exchange.getBlockPos(), b.port + b.core);
        } else if (b.point instanceof LineDevice) {
            join(b, a);
        } else if (a.point instanceof TrunkEnd one && b.point instanceof TrunkEnd two) {
            List<BlockPos> dishes = new ArrayList<>(a.dishes);
            dishes.addAll(b.dishes);
            one.setPeer(a.port, two.getBlockPos(), dishes);
            two.setPeer(b.port, one.getBlockPos(), dishes);
        }
    }

    private static void part(Terminal a, Terminal b, boolean broken) {
        for (Terminal end : new Terminal[] {a, b}) {
            if (a == null || b == null) {
                return;
            }
            if (end.point instanceof LineDevice device) {
                device.link().set(null, 0);
            } else if (end.point instanceof TrunkEnd trunk && trunk.isTrunk(end.port)) {
                trunk.setPeer(end.port, null, List.of());
            } else if (end.point instanceof ExchangeBlockEntity exchange) {
                exchange.setDevice(end.port + end.core, null);
                exchange.setBroken(end.port + end.core, broken);
            }
        }
    }

    // ---- Cables ----

    static boolean isLong(WirePoint a, WirePoint b) { return !a.getBlockPos().closerThan(b.getBlockPos(), LENGTH + 0.5); }

    /** Whether a cable makes sense: not from one telephone to another. */
    private static boolean fits(Wire wire, WirePoint a, int from, WirePoint b, int to) {
        for (int core = 0; core < wire.cores; core++) {
            Terminal one = end(a, from, core), two = end(b, to, core);
            if (one != null && two != null && (one.point == two.point || wire.isTrunk() == (one.point instanceof LineDevice
                    || two.point instanceof LineDevice) || wire.isTrunk() && !((TrunkEnd) one.point).talksTo((TrunkEnd) two.point)
                    || !wire.isTrunk() && one.point instanceof LineDevice == two.point instanceof LineDevice)) {
                return false;
            }
        }
        return true;
    }

    /** Lays a cable between two free ports. */
    public static void connect(Wire wire, WirePoint a, int from, WirePoint b, int to) {
        a.wires().put(from, new Wires.Cable(b.getBlockPos(), to, wire));
        b.wires().put(to, new Wires.Cable(a.getBlockPos(), from, wire));
        a.wiresChanged();
        b.wiresChanged();
        for (int core = 0; core < wire.cores; core++) {
            join(end(a, from, core), end(b, to, core));
        }
    }

    /** Connects a device directly to a free line. */
    public static void connect(LineDevice device, ExchangeBlockEntity exchange, int line) {
        connect(Wire.SINGLE, device, 0, exchange, line);
    }

    /**
     * Takes a cable off at both ends.
     *
     * @param broken whether the exchange should report the fault
     * @return the cable, or nothing if there is none
     */
    public static ItemStack disconnect(WirePoint point, int port, boolean broken) {
        Wires.Cable cable = point.wires().get(port);
        if (cable == null) {
            return ItemStack.EMPTY;
        }
        WirePoint far = far(point, port);
        if (far != null) {
            for (int core = 0; core < cable.wire().cores; core++) {
                part(end(point, port, core), end(far, cable.port(), core), broken);
            }
            far.wires().remove(cable.port());
            far.wiresChanged();
        }
        point.wires().remove(port);
        point.wiresChanged();
        return cable.wire().stack();
    }

    /** The block is broken: all its cables fall out. */
    public static void dismantle(WirePoint point) {
        for (int port : List.copyOf(point.wires().all().keySet())) {
            ItemStack cable = disconnect(point, port, !point.isTerminal());
            if (!cable.isEmpty()) {
                Block.popResource(point.getLevel(), point.getBlockPos(), cable);
            }
        }
    }

    /** Turns two dishes to each other. Returns false when that joins things that do not belong together. */
    public static boolean link(DishBlockEntity a, DishBlockEntity b) {
        if (!fits(Wire.AIR, a, DishBlockEntity.AIR, b, DishBlockEntity.AIR)) {
            return false;
        }
        connect(Wire.AIR, a, DishBlockEntity.AIR, b, DishBlockEntity.AIR);
        return true;
    }

    // ---- Players ----

    /**
     * A click with a cable. The second click connects two points and uses up the cable. At a pole or box
     * the next cable starts right away, as long as there are any.
     *
     * @param pointed the port under the cross-hair, or -1
     */
    public static void useCable(Player player, ItemStack stack, WirePoint clicked, int pointed) {
        Wire wire = Wire.of(stack);
        int from = Cables.heldPort(player);
        WirePoint first = Cables.held(player) instanceof WirePoint held && held != clicked && from >= 0
                && held.choose(wire, from, null) == from ? held : null;
        Terminal known = first == null ? null : end(first, from, 0);
        int to = clicked.choose(wire, pointed, known == null ? null : known.point);
        if (to < 0) {
            Cables.say(player, clicked.choose(wire, -1, null) < 0 && clicked.wires().all().isEmpty() ? "wrong_port" : "line_taken");
        } else if (first == null || !fits(wire, first, from, clicked, to)) {
            Cables.hold(player, clicked.getBlockPos(), to);
            Cables.click(player.level(), clicked.getBlockPos(), 1);
            Cables.say(player, wire == Wire.TRUNK ? "cable_to_trunk" : clicked instanceof LineDevice ? "cable_to_exchange"
                    : clicked instanceof ExchangeBlockEntity ? wire == Wire.MULTI ? "cable_to_box" : "cable_to_phone" : "cable_goes_on");
        } else if (isLong(first, clicked)) {
            Cables.say(player, "cable_short");
        } else {
            connect(wire, first, from, clicked, to);
            stack.consume(1, player);
            Cables.click(player.level(), clicked.getBlockPos(), 1.2F);
            Terminal one = end(first, from, 0), two = end(clicked, to, 0);
            Cables.release(player);
            if (one != null && two != null) {
                Terminal line = one.point instanceof ExchangeBlockEntity ? one : two;
                player.displayClientMessage(wire == Wire.TRUNK ? ((TrunkEnd) one.point).connectedTo((TrunkEnd) two.point)
                        : Component.translatable("message.tactcraft.line_connected", line.port + line.core + 1), true);
            } else {
                int next = clicked.next(to);
                if (next >= 0 && !stack.isEmpty()) {
                    Cables.hold(player, clicked.getBlockPos(), next);
                }
                Cables.say(player, next >= 0 ? "cable_goes_on" : "connected");
            }
        }
    }

    /** Gives the player a cable that was taken off. Returns false when there was none. */
    public static boolean unscrew(Player player, WirePoint point, int port) {
        ItemStack cable = disconnect(point, port, !point.isTerminal());
        if (cable.isEmpty()) {
            return false;
        }
        Cables.click(player.level(), point.getBlockPos(), 0.8F);
        player.getInventory().placeItemBackInInventory(cable);
        return true;
    }
}
