package tactcraft.mod.power;

import com.ostapyrih.voltcraft.api.VoltcraftApi;
import com.ostapyrih.voltcraft.api.device.ElectricalDevice;
import com.ostapyrih.voltcraft.api.device.InputSpec;
import com.ostapyrih.voltcraft.api.device.RelativeSide;
import java.util.function.DoubleSupplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import tactcraft.mod.Registry;
import tactcraft.mod.block.PcCaseBlockEntity;

/** The only class that knows VoltCraft. It is loaded only when that mod is installed. */
final class VoltCraftPower implements MainsPower {
    private static final double VOLTS = 230, MIN_VOLTS = 180, MAX_VOLTS = 260;

    private final ElectricalDevice device;

    /** Live at the back, neutral on the side of the power switch: the right one, looking at the front. */
    VoltCraftPower(BlockEntity owner, DoubleSupplier demand) {
        device = VoltcraftApi.device(owner)
                .input(InputSpec.constantPower(VOLTS, demand).ac().range(MIN_VOLTS, MAX_VOLTS)
                        .terminals(RelativeSide.BACK, RelativeSide.LEFT))
                .build();
    }

    static void registerDevices(IEventBus bus) {
        bus.addListener((RegisterCapabilitiesEvent event) -> event.registerBlockEntity(VoltcraftApi.DEVICE,
                Registry.PC_CASE_ENTITY.get(), (computer, nothing) -> deviceOf(computer)));
    }

    private static ElectricalDevice deviceOf(PcCaseBlockEntity computer) {
        return ((VoltCraftPower) computer.mains()).device;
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
