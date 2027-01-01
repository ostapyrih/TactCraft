package tactcraft.mod.palmtop;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import tactcraft.mod.Registry;
import tactcraft.mod.walkie.Rechargeable;

/** A computer for the pocket. Its disk, its memory and its battery stay with the item. */
public class PalmtopItem extends BlockItem implements Rechargeable {
    public PalmtopItem() { super(Registry.PALMTOP.get(), new Properties().stacksTo(1)); }

    /** A pack of 7.2 V, as in the first notebooks. */
    @Override
    public int cells() { return 6; }

    @Override
    public double ampHours() { return 1.5; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.tactcraft.palmtop").withStyle(ChatFormatting.GRAY));
        if (stack.has(DataComponents.CONTAINER)) {
            lines.add(Component.translatable("tooltip.tactcraft.with_card").withStyle(ChatFormatting.GRAY));
        }
        lines.add(Component.translatable("tooltip.tactcraft.walkie_battery", Rechargeable.percent(stack)).withStyle(ChatFormatting.GRAY));
    }

    @Override
    public boolean isBarVisible(ItemStack stack) { return Rechargeable.percent(stack) < 100; }

    @Override
    public int getBarWidth(ItemStack stack) { return (int) Math.round(13 * share(stack)); }

    @Override
    public int getBarColor(ItemStack stack) { return Rechargeable.barColor(stack); }
}
