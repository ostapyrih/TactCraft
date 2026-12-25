package tactcraft.mod.telephone;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import tactcraft.mod.Registry;

/** Four lead-acid batteries, 48 V together. A new one is full. */
public final class ExchangeBatteryItem extends Item {
    public static final double CAPACITY = 120;  // Wh

    public ExchangeBatteryItem() { super(new Properties().stacksTo(1)); }

    public static double charge(ItemStack stack) { return Math.clamp(stack.getOrDefault(Registry.UPS_CHARGE.get(), CAPACITY), 0, CAPACITY); }

    public static ItemStack withCharge(double wattHours) {
        ItemStack stack = Registry.EXCHANGE_BATTERY.toStack();
        stack.set(Registry.UPS_CHARGE.get(), wattHours);
        return stack;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.tactcraft.exchange_battery", (int) Math.ceil(100 * charge(stack) / CAPACITY))
                .withStyle(ChatFormatting.GRAY));
    }
}
