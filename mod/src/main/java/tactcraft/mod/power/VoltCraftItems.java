package tactcraft.mod.power;

import com.ostapyrih.voltcraft.api.VoltcraftApi;
import com.ostapyrih.voltcraft.api.item.BatteryBaySpec;
import com.ostapyrih.voltcraft.api.item.BatteryPowered;
import com.ostapyrih.voltcraft.api.item.BuiltInBattery;
import com.ostapyrih.voltcraft.api.item.CellSize;
import com.ostapyrih.voltcraft.api.item.RechargeableItem;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import tactcraft.mod.Registry;
import tactcraft.mod.mobile.MobileItem;
import tactcraft.mod.palmtop.PalmtopItem;
import tactcraft.mod.palmtop.PortableDriveItem;
import tactcraft.mod.pocket.PocketItem;
import tactcraft.mod.tv.TvRemoteItem;
import tactcraft.mod.walkie.Band;
import tactcraft.mod.walkie.WalkieItem;

/**
 * Radios and telephones whose battery is one of VoltCraft: it wears, freezes and loses its charge on the shelf, and every
 * charger that knows that mod fills it. Loaded only when the mod is installed.
 */
final class VoltCraftItems {
    private VoltCraftItems() { }

    static final class Walkie extends WalkieItem implements Pack {
        private final BuiltInBattery battery = Pack.of(this);

        Walkie(Band band) { super(band); }

        @Override
        public BuiltInBattery builtInBattery() { return battery; }
    }

    static final class Mobile extends MobileItem implements Pack {
        private final BuiltInBattery battery = Pack.of(this);

        Mobile(Model model) { super(model); }

        @Override
        public BuiltInBattery builtInBattery() { return battery; }
    }

    static WalkieItem walkie(Band band) { return new Walkie(band); }

    static MobileItem mobile(MobileItem.Model model) { return new Mobile(model); }

    static PalmtopItem palmtop() { return new Palmtop(); }

    static final class Palmtop extends PalmtopItem implements Pack {
        private final BuiltInBattery battery = Pack.of(this);

        @Override
        public BuiltInBattery builtInBattery() { return battery; }
    }

    static TvRemoteItem tvRemote() { return new Remote(); }

    /** Two AAA cells, as in most of them. */
    static final class Remote extends TvRemoteItem implements BatteryPowered {
        private static final BatteryBaySpec BAY = new BatteryBaySpec(CellSize.AAA, 2, WATTS, 1.8);

        @Override
        public BatteryBaySpec batteryBay() { return BAY; }

        @Override
        public boolean hasCells() { return true; }

        @Override
        public boolean hasPower(ItemStack stack) { return batteryStatus(stack, 1) == BatteryBaySpec.Status.READY; }

        @Override
        protected void drain(ItemStack stack, double watts, int ticks) { drainBattery(stack, watts / VoltcraftApi.TIME_SCALE, ticks); }

        @Override
        protected void openCells(Player player, InteractionHand hand) { openBatteryBay(player, hand); }
    }

    static PortableDriveItem portableDrive() { return new Drive(); }

    /** All AA cells fit, also those that can be charged. */
    static final class Drive extends PortableDriveItem implements BatteryPowered {
        private static final BatteryBaySpec BAY = new BatteryBaySpec(CellSize.AA, 4, BUSY_WATTS, 3.6);

        @Override
        public BatteryBaySpec batteryBay() { return BAY; }

        @Override
        public boolean hasCells() { return true; }

        @Override
        public boolean hasPower(ItemStack stack) { return batteryStatus(stack, 1) == BatteryBaySpec.Status.READY; }

        @Override
        public int percent(ItemStack stack) { return (int) Math.ceil(100 * batteryCharge(stack)); }

        /** In the time of the player, as for the batteries below. */
        @Override
        public void drain(ItemStack stack, double watts, int ticks) { drainBattery(stack, watts / VoltcraftApi.TIME_SCALE, ticks); }

        @Override
        protected void openCells(Player player, InteractionHand hand) { openBatteryBay(player, hand); }
    }

    static PocketItem pocket(boolean coloured) { return new Pocket(coloured); }

    static final class Pocket extends PocketItem implements BatteryPowered {
        private static final BatteryBaySpec FOUR = new BatteryBaySpec(CellSize.AA, 4, WATTS, 3.6), TWO = new BatteryBaySpec(CellSize.AA, 2, COLOUR_WATTS, 1.8);

        Pocket(boolean coloured) { super(coloured); }

        @Override
        public BatteryBaySpec batteryBay() { return isColoured() ? TWO : FOUR; }

        /** The interface of VoltCraft has no way to ask for them. */
        @Override
        public java.util.List<ItemStack> cells(ItemStack stack) {
            var type = net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE.get(net.minecraft.resources.ResourceLocation.parse("voltcraft:battery_bay"));
            return type != null && stack.get(type) instanceof net.minecraft.world.item.component.ItemContainerContents cells ? cells.nonEmptyStream().toList() : java.util.List.of();
        }

        @Override
        public boolean hasCells() { return true; }

        @Override
        public boolean hasPower(ItemStack stack) { return batteryStatus(stack, 1) == BatteryBaySpec.Status.READY; }

        @Override
        public int percent(ItemStack stack) { return (int) Math.ceil(100 * batteryCharge(stack)); }

        /** In the time of the player: fourteen hours on new cells, twelve with colours. */
        @Override
        public void drain(ItemStack stack, double watts, int ticks) { drainBattery(stack, watts / VoltcraftApi.TIME_SCALE, ticks); }

        @Override
        protected void openCells(Player player, InteractionHand hand) { openBatteryBay(player, hand); }
    }

    /** Between the two interfaces. An item from before VoltCraft was installed uses up its old charge first. */
    private interface Pack extends RechargeableItem, tactcraft.mod.walkie.Rechargeable {
        static BuiltInBattery of(tactcraft.mod.walkie.Rechargeable item) {
            return new BuiltInBattery(BuiltInBattery.Chemistry.NICD, item.ampHours(), item.cells());
        }

        private static boolean isOld(ItemStack stack) { return stack.has(Registry.UPS_CHARGE.get()); }

        @Override
        default double share(ItemStack stack) {
            return isOld(stack) ? tactcraft.mod.walkie.Rechargeable.super.share(stack) : batteryCharge(stack);
        }

        @Override
        default double wattHours(ItemStack stack) { return share(stack) * capacity() * (isOld(stack) ? 1 : batteryHealth(stack)); }

        /** VoltCraft counts a day of use for an hour of play. That would empty a radio in minutes, so it is taken out here. */
        @Override
        default void use(ItemStack stack, double wattHours, int ticks) {
            if (isOld(stack)) {
                tactcraft.mod.walkie.Rechargeable.super.use(stack, wattHours, ticks);
            } else {
                drainBattery(stack, wattHours * 72_000 / ticks / VoltcraftApi.TIME_SCALE, ticks);
            }
        }

        @Override
        default double wantedWatts(ItemStack stack) { return isOld(stack) ? INTO_BATTERY : chargingWatts(stack); }

        @Override
        default void fill(ItemStack stack, double watts, int ticks) {
            stack.remove(Registry.UPS_CHARGE.get());
            chargeBattery(stack, watts, ticks);
        }
    }
}
