package tactcraft.mod.tv;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.registries.DeferredItem;
import tactcraft.mod.Registry;
import tactcraft.mod.block.CaseBack;
import tactcraft.mod.block.Cables;

/** The cables between a television and what gives it a picture. Everything here runs on the server. */
public final class AvCables {
    private AvCables() { }

    /** The aerial and SCART sockets get their cables together with the first thing that has such a socket. */
    static DeferredItem<Item> item(TvInput socket) { return Registry.AV_CABLE; }

    /** A click with the cable on a computer. @param port the place at its back that was clicked, or -1 */
    public static void use(Player player, ItemStack cable, AvSource source, int port) {
        if (Cables.isWrongPort((BlockEntity) source, port, CaseBack.Card.CGA)) {
            Cables.say(player, "wrong_port");
        } else if (!source.hasSocket(TvInput.RCA)) {
            Cables.say(player, "no_av_port");
        } else if (source.television() != null) {
            Cables.say(player, "port_taken");
        } else {
            join(player, cable, (BlockEntity) source);
        }
    }

    static void use(Player player, ItemStack cable, TvBlockEntity tv) {
        if (!tv.model().has(TvInput.RCA)) {
            Cables.say(player, "tv_no_rca");
        } else if (tv.source(TvInput.RCA) != null) {
            Cables.say(player, "port_taken");
        } else {
            join(player, cable, tv);
        }
    }

    /** The first click remembers one end, the second connects both. */
    private static void join(Player player, ItemStack cable, BlockEntity clicked) {
        BlockEntity first = Cables.held(player);
        TvBlockEntity tv = clicked instanceof TvBlockEntity t ? t : first instanceof TvBlockEntity t ? t : null;
        AvSource source = clicked instanceof AvSource s ? s : first instanceof AvSource s ? s : null;
        if (tv == null || source == null || tv.source(TvInput.RCA) != null || !source.hasSocket(TvInput.RCA) || source.television() != null) {
            Cables.hold(player, clicked.getBlockPos(), -1);
            Cables.click(player.level(), clicked.getBlockPos(), 1);
            Cables.say(player, clicked == tv ? "cable_to_computer" : "cable_to_tv");
        } else if (!tv.getBlockPos().closerThan(source.getBlockPos(), TvInput.RCA.reach() + 0.5)) {
            Cables.say(player, "cable_short");
        } else {
            tv.connect(TvInput.RCA, source.getBlockPos());
            Cables.release(player);
            cable.consume(1, player);
            Cables.click(player.level(), clicked.getBlockPos(), 1.2F);
            Cables.say(player, "connected");
        }
    }

    /** Takes a cable off and gives it back. */
    public static boolean pull(Player player, TvBlockEntity tv, TvInput socket) {
        if (tv.source(socket) == null) {
            return false;
        }
        tv.connect(socket, null);
        Cables.click(player.level(), tv.getBlockPos(), 0.8F);
        player.getInventory().placeItemBackInInventory(item(socket).toStack());
        return true;
    }
}
