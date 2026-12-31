package tactcraft.mod.block;

import net.minecraft.world.entity.player.Player;

/** Something that players sit down at: a computer or a terminal. */
public interface Desk {
    /** A key event from a player, as an XT scan code. */
    void key(int scanCode);

    /** Types a text that a player brought from elsewhere. */
    void paste(String text);

    void togglePower(Player player);
}
