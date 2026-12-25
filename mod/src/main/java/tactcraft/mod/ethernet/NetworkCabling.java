package tactcraft.mod.ethernet;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.CaseBack;
import tactcraft.mod.block.PcCaseBlockEntity;
import tactcraft.mod.ethernet.Coax.End;
import tactcraft.mod.ethernet.Coax.Node;

/** What players do with T-pieces, cables and terminators. Runs on the server. */
public final class NetworkCabling {
    private NetworkCabling() { }

    public static boolean isPart(ItemStack stack) {
        return stack.is(Registry.BNC_TEE.get()) || stack.is(Registry.BNC_TERMINATOR.get()) || stack.is(Registry.NETWORK_COAX_CABLE.get());
    }

    /** @param port the part of the back of the case that was clicked, or -1 */
    public static void use(Player player, ItemStack stack, PcCaseBlockEntity computer, int port) {
        Coax coax = Coax.of((ServerLevel) player.level());
        boolean tee = stack.is(Registry.BNC_TEE.get());
        int at = choose(coax, computer, port, tee);
        if (at < 0) {
            Cables.say(player, at == NO_CARD ? "no_network_port" : at == NO_TEE ? "no_tee" : "port_taken");
            return;
        }
        Node node = computer.network().node(at);
        if (tee) {
            coax.addTee(node);
        } else if (stack.is(Registry.BNC_TERMINATOR.get())) {
            coax.terminate(node, coax.freeSide(node));
        } else {
            Node first = Cables.held(player) instanceof PcCaseBlockEntity other ? new Node(other.getBlockPos(), Cables.heldPort(player)) : null;
            if (first == null || first.equals(node) || coax.freeSide(first) < 0) {
                Cables.hold(player, node.pos(), at);
                Cables.click(player.level(), node.pos(), 1);
                Cables.say(player, "cable_to_tee");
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
        computer.network().describe(player, at);
    }

    private static final int NO_CARD = -1, NO_TEE = -2, TAKEN = -3;

    /** The card that was pointed at, or else the first one where the part fits, or what is wrong. */
    private static int choose(Coax coax, PcCaseBlockEntity computer, int port, boolean tee) {
        int problem = NO_CARD;
        boolean pointed = computer.network().isPort(port);
        for (int i = pointed ? port : 0; i < (pointed ? port + 1 : CaseBack.CARDS); i++) {
            if (computer.network().isPort(i)) {
                Node node = computer.network().node(i);
                boolean has = coax.tee(node) != null;
                if (tee ? !has : coax.freeSide(node) >= 0) {
                    return i;
                }
                problem = Math.min(problem, has ? TAKEN : NO_TEE);
            }
        }
        return problem;
    }

    /** A screwdriver takes off one thing at a time. Returns false when the card is bare. */
    public static boolean unscrew(Player player, PcCaseBlockEntity computer, int port) {
        ItemStack part = Coax.of((ServerLevel) player.level()).pull(computer.network().node(port));
        if (part.isEmpty()) {
            return false;
        }
        Cables.click(player.level(), computer.getBlockPos(), 0.8F);
        player.getInventory().placeItemBackInInventory(part);
        return true;
    }
}
