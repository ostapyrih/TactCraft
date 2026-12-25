package tactcraft.mod.ethernet;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.ethernet.Coax.End;
import tactcraft.mod.ethernet.Coax.Node;

/** What players do with T-pieces, cables and terminators. Runs on the server. */
public final class NetworkCabling {
    private NetworkCabling() { }

    public static boolean isPart(ItemStack stack) {
        return stack.is(Registry.BNC_TEE.get()) || stack.is(Registry.BNC_TERMINATOR.get()) || stack.is(Registry.NETWORK_COAX_CABLE.get())
                || stack.is(Registry.NETWORK_UTP_CABLE.get());
    }

    /** @param port the socket that was clicked, or -1 */
    public static void use(Player player, ItemStack stack, NetworkDevice device, int port) {
        if (stack.is(Registry.NETWORK_UTP_CABLE.get())) {
            usePair(player, stack, device, port);
            return;
        }
        Coax coax = Coax.of((ServerLevel) player.level());
        boolean tee = stack.is(Registry.BNC_TEE.get());
        int at = choose(coax, device, port, tee);
        if (at < 0) {
            Cables.say(player, at == NO_CARD ? "no_network_port" : at == NO_TEE ? "no_tee" : "port_taken");
            return;
        }
        Node node = device.node(at);
        if (tee) {
            coax.addTee(node);
        } else if (stack.is(Registry.BNC_TERMINATOR.get())) {
            coax.terminate(node, coax.freeSide(node));
        } else {
            Node first = held(player);
            if (first == null || first.equals(node) || coax.freeSide(first) < 0) {
                take(player, node, "cable_to_tee");
                return;
            }
            if (!first.pos().closerThan(node.pos(), Coax.LONGEST_CABLE + 0.5)) {
                Cables.say(player, "cable_short");
                return;
            }
            coax.connect(new End(first, coax.freeSide(first)), new End(node, coax.freeSide(node)));
            Cables.release(player);
        }
        stack.consume(1, player);
        Cables.click(player.level(), node.pos(), 1.2F);
        device.describe(player, at);
    }

    /** Where the first end of a cable in the hand is, or null. */
    private static Node held(Player player) {
        BlockPos pos = Cables.heldPos(player);
        return pos == null || Cables.heldPort(player) < 0 || NetworkDevice.at(player.level(), pos) == null ? null : new Node(pos, Cables.heldPort(player));
    }

    private static void take(Player player, Node node, String message) {
        Cables.hold(player, node.pos(), node.port());
        Cables.click(player.level(), node.pos(), 1);
        Cables.say(player, message);
    }

    private static void usePair(Player player, ItemStack cable, NetworkDevice device, int port) {
        TwistedPairs pairs = TwistedPairs.of((ServerLevel) player.level());
        boolean pointed = port >= 0 && device.hasRj45(port), any = false;
        int at = -1;
        for (int i = pointed ? port : 0; i < (pointed ? port + 1 : NetworkDevice.PORTS) && at < 0; i++) {
            any |= device.hasRj45(i);
            at = device.hasRj45(i) && pairs.other(device.node(i)) == null ? i : -1;
        }
        if (at < 0) {
            Cables.say(player, any ? "port_taken" : "no_rj45");
            return;
        }
        Node node = device.node(at), first = held(player);
        NetworkDevice other = first == null ? null : NetworkDevice.at(player.level(), first.pos());
        if (other == null || first.pos().equals(node.pos()) || !other.hasRj45(first.port()) || pairs.other(first) != null) {
            take(player, node, device instanceof HubBlockEntity ? "cable_from_hub" : "cable_to_hub");
        } else if (!(device instanceof HubBlockEntity) && !(other instanceof HubBlockEntity)) {
            Cables.say(player, "cable_needs_hub");
        } else if (!first.pos().closerThan(node.pos(), TwistedPairs.LONGEST_CABLE + 0.5)) {
            Cables.say(player, "cable_short");
        } else {
            pairs.connect(first, node);
            Cables.release(player);
            cable.consume(1, player);
            Cables.click(player.level(), node.pos(), 1.2F);
            device.describe(player, at);
        }
    }

    private static final int NO_CARD = -1, NO_TEE = -2, TAKEN = -3;

    /** The socket that was pointed at, or else the first one where the part fits, or what is wrong. */
    private static int choose(Coax coax, NetworkDevice device, int port, boolean tee) {
        int problem = NO_CARD;
        boolean pointed = port >= 0 && device.hasBnc(port);
        for (int i = pointed ? port : 0; i < (pointed ? port + 1 : NetworkDevice.PORTS); i++) {
            if (device.hasBnc(i)) {
                Node node = device.node(i);
                boolean has = coax.tee(node) != null;
                if (tee ? !has : coax.freeSide(node) >= 0) {
                    return i;
                }
                problem = Math.min(problem, has ? TAKEN : NO_TEE);
            }
        }
        return problem;
    }

    /** A screwdriver takes off one thing at a time. Returns false when there is nothing. */
    public static boolean unscrew(Player player, NetworkDevice device, int port) {
        ItemStack part = pull((ServerLevel) player.level(), device.node(port));
        if (part.isEmpty()) {
            return false;
        }
        Cables.click(player.level(), device.node(port).pos(), 0.8F);
        player.getInventory().placeItemBackInInventory(part);
        return true;
    }

    /** Takes one thing off a socket: its twisted pair, or what is on the T-piece, or that. */
    static ItemStack pull(ServerLevel level, Node node) {
        return TwistedPairs.of(level).pull(node) ? Registry.NETWORK_UTP_CABLE.toStack() : Coax.of(level).pull(node);
    }
}
