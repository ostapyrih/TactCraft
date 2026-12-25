package tactcraft.mod.walkie;

import net.minecraft.world.item.ItemStack;
import tactcraft.mod.Registry;

/** An item with a battery that fits into the {@link ChargerBlock}. With VoltCraft its battery is one of that mod. */
public interface Rechargeable {
    /** What a charger gives to a battery that takes all, W. */
    double INTO_BATTERY = 28;

    double CELL_VOLTS = 1.2;

    /** Nickel-cadmium cells in series, as everything portable had them until the nineties. */
    int cells();

    double ampHours();

    /** Of a new, full battery, Wh. */
    default double capacity() { return cells() * CELL_VOLTS * ampHours(); }

    /** How full it is, 0 to 1. */
    default double share(ItemStack stack) {
        return Math.clamp(stack.getOrDefault(Registry.UPS_CHARGE.get(), capacity()) / capacity(), 0, 1);
    }

    default double wattHours(ItemStack stack) { return share(stack) * capacity(); }

    /** @param ticks during which it was used */
    default void use(ItemStack stack, double wattHours, int ticks) {
        stack.set(Registry.UPS_CHARGE.get(), Math.max(0, wattHours(stack) - wattHours));
    }

    /** What it takes from a charger now, W. */
    default double wantedWatts(ItemStack stack) { return share(stack) < 1 ? INTO_BATTERY : 0; }

    default void fill(ItemStack stack, double watts, int ticks) {
        stack.set(Registry.UPS_CHARGE.get(), Math.min(capacity(), wattHours(stack) + watts * ticks / 72_000));
    }

    // ---- For a stack ----

    static double charge(ItemStack stack) { return stack.getItem() instanceof Rechargeable item ? item.wattHours(stack) : 0; }

    static void drain(ItemStack stack, double wattHours, int ticks) {
        if (stack.getItem() instanceof Rechargeable item && wattHours > 0) {
            item.use(stack, wattHours, ticks);
        }
    }

    static int percent(ItemStack stack) { return stack.getItem() instanceof Rechargeable item ? (int) Math.ceil(100 * item.share(stack)) : 0; }

    static int barColor(ItemStack stack) { return percent(stack) > 20 ? 0x5DB85D : 0xE84C3C; }
}
