package tactcraft.mod.power;

import com.ostapyrih.voltcraft.api.VoltcraftApi;
import com.ostapyrih.voltcraft.api.device.ElectricalDevice;
import com.ostapyrih.voltcraft.api.device.ElectricalPort;
import com.ostapyrih.voltcraft.api.device.InputSpec;
import com.ostapyrih.voltcraft.api.device.PlugType;
import com.ostapyrih.voltcraft.api.device.RelativeSide;
import java.util.Arrays;
import java.util.function.DoubleSupplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import tactcraft.mod.Registry;
import tactcraft.mod.block.PcCaseBlock;

/** The only class that knows VoltCraft. It is loaded only when that mod is installed. */
final class VoltCraftPower implements MainsPower {
    private static final double VOLTS = 230, MIN_VOLTS = 180, MAX_VOLTS = 260;

    private final ElectricalDevice device;
    private final double maxVolts;

    /** Every device has an inlet for a cord. VoltCraft draws the cord and remembers the socket. */
    VoltCraftPower(BlockEntity owner, DoubleSupplier demand, Inlet inlet, DoubleSupplier celsius) {
        double low = inlet.plug().volts;
        maxVolts = low > 0 ? 1.1 * low : MAX_VOLTS;
        // Narrow enough to refuse the adapter with the next voltage.
        InputSpec spec = low > 0 ? InputSpec.constantPower(low, demand).range(0.9 * low, maxVolts)
                : InputSpec.constantPower(VOLTS, demand).range(MIN_VOLTS, MAX_VOLTS);
        spec = cord(spec, inlet.plug()).cordAt(inlet.x(), inlet.y(), inlet.z(), inlet.atTheSide() ? RelativeSide.RIGHT : RelativeSide.BACK);
        ElectricalDevice.Builder builder = VoltcraftApi.device(owner).input(spec).onTick(this::recover);
        device = (celsius != null ? builder.temperature(celsius) : builder).build();
    }

    private VoltCraftPower(BlockEntity owner, InputSpec spec, double maxVolts) {
        this.maxVolts = maxVolts;
        device = VoltcraftApi.device(owner).input(spec).onTick(this::recover).build();
    }

    /** Plus at the back, minus on top. The range suits 15 lithium cells as well as four lead-acid batteries of 12 V. */
    static VoltCraftPower battery(BlockEntity owner, DoubleSupplier demand) {
        return new VoltCraftPower(owner, InputSpec.constantPower(48, demand).dc().range(40, 60)
                .terminals(RelativeSide.BACK, RelativeSide.TOP), 60);
    }

    /** A small device does not mind a thick cord, but a metal case needs the earth. */
    private static InputSpec cord(InputSpec spec, Plug plug) {
        return switch (plug) {
            case FLAT -> spec.plug(PlugType.EURO, PlugType.SCHUKO);
            case EARTHED -> spec.plug(PlugType.SCHUKO);
            case THREE_PHASE -> spec.plug(PlugType.CEE_16);
            case DC_12, DC_16, DC_21, DC_24 -> spec.plug(PlugType.DC);
        };
    }

    /** Since 0.13 all its adapters have the same plug. */
    static boolean isSupported() {
        return Arrays.stream(PlugType.values()).anyMatch(type -> type.name().equals("DC"));
    }

    static void register(IEventBus bus) {
        bus.addListener((RegisterCapabilitiesEvent event) -> {
            registerDevice(event, Registry.PC_CASE_ENTITY.get());
            registerDevice(event, Registry.MONITOR_ENTITY.get());
            registerDevice(event, Registry.TV_ENTITY.get());
            registerDevice(event, Registry.SPEAKERS_ENTITY.get());
            registerDevice(event, Registry.CONSOLE_ENTITY.get());
            registerDevice(event, Registry.PROGRAMMER_ENTITY.get());
            registerDevice(event, Registry.ERASER_ENTITY.get());
            registerDevice(event, Registry.RADIO_MODEM_ENTITY.get());
            registerDevice(event, Registry.TERMINAL_ENTITY.get());
            registerDevice(event, Registry.EXCHANGE_ENTITY.get());
            registerDevice(event, Registry.ENDER_ARCHIVE_ENTITY.get());
            registerDevice(event, Registry.PHONE_MODEM_ENTITY.get());
            registerDevice(event, Registry.PRINTER_ENTITY.get());
            registerDevice(event, Registry.HUB_ENTITY.get());
            registerDevice(event, Registry.SERVER_RACK_ENTITY.get());
            registerDevice(event, Registry.CHARGER_ENTITY.get());
            registerDevice(event, Registry.PALMTOP_ENTITY.get());
            registerDevice(event, Registry.BASE_STATION_ENTITY.get());
            registerDevice(event, Registry.REPEATER_ENTITY.get());
            registerDevice(event, Registry.JAMMER_ENTITY.get());
            registerDevice(event, Registry.ANALYZER_ENTITY.get());
            registerDevice(event, Registry.TOWER_ENTITY.get());
            registerDevice(event, Registry.MOBILE_SWITCH_ENTITY.get());
            registerDevice(event, Registry.HOME_REGISTER_ENTITY.get());
            registerDevice(event, Registry.DISH_ENTITY.get());
            registerDevice(event, Registry.BATTERY_CABINET_ENTITY.get());
        });
        // Before VoltCraft, which looks only at the block that was clicked.
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, PcCaseBlock::mainsClick);
    }

    private static <T extends BlockEntity & Appliance> void registerDevice(RegisterCapabilitiesEvent event, BlockEntityType<T> type) {
        event.registerBlockEntity(VoltcraftApi.DEVICE, type, (owner, nothing) -> ((VoltCraftPower) owner.mains()).device);
    }

    @Override
    public boolean isPresent() { return device.input().isPowered(); }

    /** Too high a voltage switches a device off for good. Most have no button that would end this, so a good voltage does. */
    private void recover() {
        ElectricalPort input = device.input();
        if (input.isLatched() && Math.abs(input.reading().volts()) <= maxVolts) {
            input.reset();
        }
    }

    @Override
    public double watts() { return device.input().reading().watts(); }

    @Override
    public void reset() { device.input().reset(); }

    @Override
    public void attach() { device.attach(); }

    @Override
    public void detach() { device.detach(); }

    @Override
    public void save(CompoundTag tag) { device.save(tag); }

    @Override
    public void load(CompoundTag tag) { device.load(tag); }
}
