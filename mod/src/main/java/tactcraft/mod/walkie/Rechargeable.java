package tactcraft.mod.walkie;

import net.minecraft.world.item.ItemStack;
import tactcraft.mod.Registry;

/** An item with a battery that fits into the {@link ChargerBlock}. */
public interface Rechargeable {
    /** Of a full battery, Wh. */
    double capacity();

    private static double capacity(ItemStack stack) { return stack.getItem() instanceof Rechargeable item ? item.capacity() : 0; }

    static double charge(ItemStack stack) {
        double capacity = capacity(stack);
        return Math.clamp(stack.getOrDefault(Registry.UPS_CHARGE.get(), capacity), 0, capacity);
    }

    static void setCharge(ItemStack stack, double wattHours) {
        stack.set(Registry.UPS_CHARGE.get(), Math.clamp(wattHours, 0, capacity(stack)));
    }

    static int percent(ItemStack stack) { return (int) Math.ceil(100 * charge(stack) / capacity(stack)); }

    static int barColor(ItemStack stack) { return percent(stack) > 20 ? 0x5DB85D : 0xE84C3C; }
}
