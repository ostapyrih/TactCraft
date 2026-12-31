package tactcraft.mod.console;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/** A chip with a game on it. */
public final class ChipItem extends Item {
    public ChipItem() { super(new Properties()); }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        WrittenGame game = WrittenGame.of(stack);
        if (game != null) {
            lines.add(Component.literal(game.title()).withStyle(ChatFormatting.GRAY));
        }
        lines.add(Component.translatable(game != null && game.pocket() ? "tooltip.tactcraft.chip_pocket" : "tooltip.tactcraft.chip_written").withStyle(ChatFormatting.GRAY));
    }
}
