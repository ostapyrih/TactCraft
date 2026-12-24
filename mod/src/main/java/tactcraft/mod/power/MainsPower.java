package tactcraft.mod.power;

import java.util.function.DoubleSupplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;

/** The mains side of a device. Without VoltCraft there is no electricity in the game and everything just runs. */
public interface MainsPower {
    /** Whether the voltage is there and good enough to work. */
    boolean isPresent();

    /** Power taken from the mains now, W. */
    double watts();

    /** Connects again after a surge. Pressing the power switch does it. */
    void reset();

    void attach();

    void detach();

    void save(CompoundTag tag);

    void load(CompoundTag tag);

    /** @param demand what the device takes from the mains, W, asked every tick; 0 when it is off */
    static MainsPower of(BlockEntity owner, DoubleSupplier demand) {
        return hasElectricity() ? new VoltCraftPower(owner, demand) : new FreePower();
    }

    static void register(IEventBus bus) {
        if (hasElectricity()) {
            VoltCraftPower.registerDevices(bus);
        }
    }

    private static boolean hasElectricity() { return ModList.get().isLoaded("voltcraft"); }
}
