package tactcraft.mod.printer;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/** A printed label. Together with a cartridge it makes one that looks like a game of its own. */
public final class StickerItem extends Item {
    public StickerItem() { super(new Properties()); }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        title(stack, lines);
        lines.add(Component.translatable("tooltip.tactcraft.sticker_use").withStyle(ChatFormatting.DARK_GRAY));
    }

    /** The name on the sticker, if there is one. */
    public static void title(ItemStack stack, List<Component> lines) {
        Sticker sticker = Sticker.of(stack);
        if (sticker != null && !sticker.title().isEmpty()) {
            lines.add(Component.translatable("tooltip.tactcraft.sticker", sticker.title()).withStyle(ChatFormatting.YELLOW));
        }
    }
}
