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

    /** SCART gets its cable together with the first thing that has such a socket. */
    static DeferredItem<Item> item(TvInput socket) { return socket == TvInput.ANTENNA ? Registry.TV_ANTENNA_CABLE : Registry.AV_CABLE; }

    /** What such a cable goes into, or null if it is something else. */
    public static TvInput kind(ItemStack stack) {
        return stack.is(Registry.AV_CABLE.get()) ? TvInput.RCA : stack.is(Registry.TV_ANTENNA_CABLE.get()) ? TvInput.ANTENNA : null;
    }

    /** A click with the cable on a computer or a console. @param port the place at the back of a computer that was clicked, or -1 */
    public static void use(Player player, ItemStack cable, AvSource source, int port) {
        TvInput kind = kind(cable);
        if (Cables.isWrongPort((BlockEntity) source, port, CaseBack.Card.CGA)) {
            Cables.say(player, "wrong_port");
        } else if (!source.hasSocket(kind)) {
            Cables.say(player, kind == TvInput.ANTENNA ? "no_tv_antenna_port" : "no_av_port");
        } else if (source.television(kind) != null) {
            Cables.say(player, "port_taken");
        } else {
            join(player, cable, kind, (BlockEntity) source);
        }
    }

    static void use(Player player, ItemStack cable, TvBlockEntity tv) {
        TvInput kind = kind(cable);
        if (!tv.model().has(kind)) {
            Cables.say(player, "tv_no_rca");
        } else if (tv.source(kind) != null) {
            Cables.say(player, "port_taken");
        } else {
            join(player, cable, kind, tv);
        }
    }

    /** The first click remembers one end, the second connects both. */
    private static void join(Player player, ItemStack cable, TvInput kind, BlockEntity clicked) {
        BlockEntity first = Cables.held(player);
        TvBlockEntity tv = clicked instanceof TvBlockEntity t ? t : first instanceof TvBlockEntity t ? t : null;
        AvSource source = clicked instanceof AvSource s ? s : first instanceof AvSource s ? s : null;
        if (tv == null || source == null || !tv.model().has(kind) || tv.source(kind) != null || !source.hasSocket(kind) || source.television(kind) != null) {
            Cables.hold(player, clicked.getBlockPos(), -1);
            Cables.click(player.level(), clicked.getBlockPos(), 1);
            Cables.say(player, clicked != tv ? "cable_to_tv" : kind == TvInput.ANTENNA ? "cable_to_console" : "cable_to_av");
        } else if (!tv.getBlockPos().closerThan(source.getBlockPos(), kind.reach() + 0.5)) {
            Cables.say(player, "cable_short");
        } else if (kind == TvInput.RCA && source.hasSound() && tv.soundSource() != null) {
            Cables.say(player, "tv_sound_taken");
        } else {
            tv.connect(kind, source.getBlockPos());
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
