package tactcraft.mod.power;

import java.util.function.DoubleSupplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import tactcraft.mod.TactCraft;
import tactcraft.mod.mobile.MobileItem;
import tactcraft.mod.palmtop.PalmtopItem;
import tactcraft.mod.palmtop.PortableDriveItem;
import tactcraft.mod.pocket.PocketItem;
import tactcraft.mod.tv.TvRemoteItem;
import tactcraft.mod.walkie.Band;
import tactcraft.mod.walkie.WalkieItem;

/** The mains cord of a device. Without VoltCraft there is no electricity in the game and everything just runs. */
public interface MainsPower {
    boolean ELECTRICITY = hasElectricity();

    /** A block entity with a cord of its own. */
    interface Appliance {
        MainsPower mains();
    }

    /** Where the cord enters: middle of the socket, in pixels of the model that faces north. */
    record Inlet(double x, double y, double z, Plug plug) {
        public Inlet(double x, double y, double z) { this(x, y, z, Plug.EARTHED); }

        /** The others are at the back. */
        boolean atTheSide() { return x >= 15; }
    }

    /** FLAT is for small devices without a metal case, up to 2.5 A. It also goes into the common socket. THREE_PHASE is the red one, 11 kW.
     * The others are the round one of an adapter that gives 2 A. Most devices need 12 V; where its 24 W are too few, take the
     * lowest voltage that is enough, with a tenth to spare for the cord. */
    enum Plug {
        FLAT, EARTHED, THREE_PHASE, DC_12(12), DC_16(16), DC_21(21), DC_24(24);

        /** Of the adapter, 0 for a plug of the mains. */
        final double volts;

        Plug() { this(0); }

        Plug(double volts) { this.volts = volts; }
    }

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
    static MainsPower of(BlockEntity owner, DoubleSupplier demand, Inlet inlet) {
        return ELECTRICITY ? new VoltCraftPower(owner, demand, inlet, null) : new FreePower();
    }

    /** @param celsius its temperature, for instruments that show it; NaN while it is not known */
    static MainsPower of(BlockEntity owner, DoubleSupplier demand, Inlet inlet, DoubleSupplier celsius) {
        return ELECTRICITY ? new VoltCraftPower(owner, demand, inlet, celsius) : new FreePower();
    }

    /** For a device without a cord. */
    static MainsPower none() { return new NoPower(); }

    /** Terminals for 48 V from a battery. Nothing comes from them without VoltCraft. */
    static MainsPower battery(BlockEntity owner, DoubleSupplier demand) {
        return ELECTRICITY ? VoltCraftPower.battery(owner, demand) : new NoPower();
    }

    // The classes of VoltCraftItems must not be named here: Java would load them, and without VoltCraft that fails.

    /** With VoltCraft its battery is one of that mod. */
    static WalkieItem walkie(Band band) { return ELECTRICITY ? VoltCraftItems.walkie(band) : new WalkieItem(band); }

    static MobileItem mobile(MobileItem.Model model) { return ELECTRICITY ? VoltCraftItems.mobile(model) : new MobileItem(model); }

    static PalmtopItem palmtop() { return ELECTRICITY ? VoltCraftItems.palmtop() : new PalmtopItem(); }

    static TvRemoteItem tvRemote() { return ELECTRICITY ? VoltCraftItems.tvRemote() : new TvRemoteItem(); }

    static PocketItem pocket(boolean coloured) { return ELECTRICITY ? VoltCraftItems.pocket(coloured) : new PocketItem(coloured); }

    static PortableDriveItem portableDrive() { return ELECTRICITY ? VoltCraftItems.portableDrive() : new PortableDriveItem(); }

    static void register(IEventBus bus) {
        if (ELECTRICITY) {
            VoltCraftPower.register(bus);
        }
    }

    private static boolean hasElectricity() {
        if (!ModList.get().isLoaded("voltcraft")) {
            return false;
        }
        if (!VoltCraftPower.isSupported()) {
            TactCraft.LOG.error("This VoltCraft is too old: it has not the round plug of its adapters. Computers run without electricity until it is updated");
            return false;
        }
        return true;
    }
}
