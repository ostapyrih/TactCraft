package tactcraft.mod.telephone;

import java.util.function.Supplier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import tactcraft.mod.Registry;

/** Kinds of telephone cable. */
public enum Wire {
    /** One line. */
    SINGLE(1, () -> Registry.PHONE_CABLE.get()),
    /** Twelve lines, from an exchange to a distribution box. */
    MULTI(12, () -> Registry.PHONE_CABLE_MULTI.get()),
    /** Between two exchanges. */
    TRUNK(1, () -> Registry.TRUNK_CABLE.get());

    /** Lines in it. */
    public final int cores;
    private final Supplier<Item> item;

    Wire(int cores, Supplier<Item> item) {
        this.cores = cores;
        this.item = item;
    }

    ItemStack stack() { return new ItemStack(item.get()); }

    /** Returns null if the item is no telephone cable. */
    static Wire of(ItemStack stack) {
        for (Wire wire : values()) {
            if (stack.is(wire.item.get())) {
                return wire;
            }
        }
        return null;
    }
}
