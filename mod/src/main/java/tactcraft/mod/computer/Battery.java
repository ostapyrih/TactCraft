package tactcraft.mod.computer;

import net.minecraft.world.item.ItemStack;
import tactcraft.mod.Registry;

/** The battery of an uninterruptible power supply. Its charge stays with the item. */
public final class Battery {
    public static final double CAPACITY = 30;  // Wh
    public static final double CHARGING_WATTS = 25;
    private static final double INVERTER_EFFICIENCY = 0.8, CHARGING_EFFICIENCY = 0.85;

    private Battery() { }

    /** Wh. A new one is full. */
    public static double charge(ItemStack ups) { return ups.getOrDefault(Registry.UPS_CHARGE.get(), CAPACITY); }

    public static int percent(ItemStack ups) { return (int) Math.ceil(100 * charge(ups) / CAPACITY); }

    /** @param watts what the computer takes */
    public static void drain(ItemStack ups, double watts, double seconds) {
        set(ups, charge(ups) - watts / INVERTER_EFFICIENCY * seconds / 3600);
    }

    public static void charge(ItemStack ups, double seconds) {
        set(ups, charge(ups) + CHARGING_WATTS * CHARGING_EFFICIENCY * seconds / 3600);
    }

    private static void set(ItemStack ups, double charge) {
        ups.set(Registry.UPS_CHARGE.get(), Math.clamp(charge, 0, CAPACITY));
    }
}
