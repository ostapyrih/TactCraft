package tactcraft.mod.telephone;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;

/** What players do with telephone cable. Everything here runs on the server. */
public final class Lines {
    /** Real lines run for kilometres; this is what is still drawn well. */
    static final int LENGTH = 64;

    private Lines() { }

    /**
     * A click with the cable on a telephone or an exchange. The second click connects them and uses up the cable.
     *
     * @param socket the one of the exchange that was pointed at, or -1 for the first free one
     */
    static void useCable(Player player, ItemStack cable, BlockEntity clicked, int socket) {
        if (clicked instanceof LineBlockEntity device && device.exchangePos() != null) {
            Cables.say(player, "line_taken");
            return;
        }
        if (clicked instanceof ExchangeBlockEntity exchange) {
            socket = socket < 0 ? exchange.freeLine() : socket;
            if (socket < 0 || exchange.device(socket) != null) {
                Cables.say(player, "line_taken");
                return;
            }
        }
        BlockEntity first = Cables.held(player);
        LineBlockEntity device = clicked instanceof LineBlockEntity d ? d : first instanceof LineBlockEntity d ? d : null;
        ExchangeBlockEntity exchange = clicked instanceof ExchangeBlockEntity e ? e : first instanceof ExchangeBlockEntity e ? e : null;
        int line = clicked == exchange ? socket : exchange != null ? Cables.heldPort(player) : -1;
        if (device == null || exchange == null || device.exchangePos() != null || line < 0 || exchange.device(line) != null) {
            Cables.hold(player, clicked.getBlockPos(), socket);
            Cables.click(player.level(), clicked.getBlockPos(), 1);
            Cables.say(player, clicked instanceof ExchangeBlockEntity ? "cable_to_phone" : "cable_to_exchange");
        } else if (!device.getBlockPos().closerThan(exchange.getBlockPos(), LENGTH + 0.5)) {
            Cables.say(player, "cable_short");
        } else {
            connect(device, exchange, line);
            Cables.release(player);
            cable.consume(1, player);
            Cables.click(player.level(), clicked.getBlockPos(), 1.2F);
            player.displayClientMessage(Component.translatable("message.tactcraft.line_connected", line + 1), true);
        }
    }

    /** Connects a device without a cable to a free line. */
    public static void connect(LineBlockEntity device, ExchangeBlockEntity exchange, int line) {
        exchange.setDevice(line, device.getBlockPos());
        device.setLine(exchange.getBlockPos(), line);
    }

    static void unscrew(Player player, LineBlockEntity device) {
        BlockPos pos = device.getBlockPos();
        if (device.disconnect()) {
            Cables.click(player.level(), pos, 0.8F);
            player.getInventory().placeItemBackInInventory(Registry.PHONE_CABLE.toStack());
        }
    }
}
