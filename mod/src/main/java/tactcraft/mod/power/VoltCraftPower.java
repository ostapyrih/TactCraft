package tactcraft.mod.power;

import com.ostapyrih.voltcraft.api.VoltcraftApi;
import com.ostapyrih.voltcraft.api.device.ElectricalDevice;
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

    /** Since 0.5 a device can tell where its cord enters. */
    private static final boolean CORDS = has("cordAt", double.class, double.class, double.class);

    /** Since 0.6 plugs have types. Before that all had the same one. */
    private static final boolean PLUG_TYPES = Arrays.stream(InputSpec.class.getMethods())
            .anyMatch(method -> method.getName().equals("plug") && method.getParameterCount() == 1);

    /** Since 0.8 players craft the cords, and a device tells which ones fit. */
    private static final boolean CRAFTED_CORDS = Arrays.stream(InputSpec.class.getMethods())
            .anyMatch(method -> method.getName().equals("plug") && method.getParameterCount() == 2);

    /** Since 0.7.1 its instruments show how hot a device is. */
    private static final boolean TEMPERATURE = Arrays.stream(ElectricalDevice.Builder.class.getMethods())
            .anyMatch(method -> method.getName().equals("temperature"));

    private final ElectricalDevice device;

    /** Every device has an inlet for a cord. VoltCraft draws the cord and remembers the socket. */
    VoltCraftPower(BlockEntity owner, DoubleSupplier demand, Inlet inlet, DoubleSupplier celsius) {
        InputSpec spec = InputSpec.constantPower(VOLTS, demand).range(MIN_VOLTS, MAX_VOLTS);
        spec = CRAFTED_CORDS ? Types.cord(spec, inlet.plug()) : PLUG_TYPES ? Types.plug(spec, inlet.plug()) : spec.plug();
        if (CORDS) {
            spec = spec.cordAt(inlet.x(), inlet.y(), inlet.z());
        }
        ElectricalDevice.Builder builder = VoltcraftApi.device(owner).input(spec);
        device = (celsius != null && TEMPERATURE ? builder.temperature(celsius) : builder).build();
    }

    private VoltCraftPower(ElectricalDevice device) { this.device = device; }

    /** Plus at the back, minus on top. The range suits 15 lithium cells as well as four lead-acid batteries of 12 V. */
    static VoltCraftPower battery(BlockEntity owner, DoubleSupplier demand) {
        return new VoltCraftPower(VoltcraftApi.device(owner).input(InputSpec.constantPower(48, demand).dc().range(40, 60)
                .terminals(RelativeSide.BACK, RelativeSide.TOP)).build());
    }

    /** Apart, so that older versions, which lack the class, never look for it. */
    private static final class Types {
        static InputSpec plug(InputSpec spec, Plug plug) {
            return spec.plug(switch (plug) {
                case FLAT -> PlugType.EURO;
                case EARTHED -> PlugType.SCHUKO;
                case THREE_PHASE -> PlugType.CEE_16;
            });
        }

        /** A small device does not mind a thick cord, but a metal case needs the earth. */
        static InputSpec cord(InputSpec spec, Plug plug) {
            return switch (plug) {
                case FLAT -> spec.plug(PlugType.EURO, PlugType.SCHUKO);
                case EARTHED -> spec.plug(PlugType.SCHUKO);
                case THREE_PHASE -> spec.plug(PlugType.CEE_16);
            };
        }
    }

    static boolean isSupported() { return has("plug"); }

    private static boolean has(String method, Class<?>... arguments) {
        try {
            InputSpec.class.getMethod(method, arguments);
            return true;
        } catch (NoSuchMethodException e) {
            return false;
        }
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
