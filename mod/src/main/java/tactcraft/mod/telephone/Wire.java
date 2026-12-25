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
    TRUNK(1, () -> Registry.TRUNK_CABLE.get()),
    /** Not a cable: the radio link between two dishes, which carries a trunk. */
    AIR(1, null);

    /** Lines in it. */
    public final int cores;
    private final Supplier<Item> item;

    Wire(int cores, Supplier<Item> item) {
        this.cores = cores;
        this.item = item;
    }

    ItemStack stack() { return item == null ? ItemStack.EMPTY : new ItemStack(item.get()); }

    boolean isTrunk() { return this == TRUNK || this == AIR; }

    /** Returns null if the item is no telephone cable. */
    public static Wire of(ItemStack stack) {
        for (Wire wire : values()) {
            if (wire.item != null && stack.is(wire.item.get())) {
                return wire;
            }
        }
        return null;
    }
}
