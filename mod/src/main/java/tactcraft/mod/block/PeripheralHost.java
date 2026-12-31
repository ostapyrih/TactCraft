package tactcraft.mod.block;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** Where monitors, keyboards and mice are plugged in: a computer, or a switch box in front of several. */
public interface PeripheralHost {
    BlockPos getBlockPos();

    /** Position of the device at a port, or null when it is free. */
    BlockPos device(PeripheralBlockEntity.Port port);

    /** Returns false when another device is at that port. */
    boolean attach(PeripheralBlockEntity device);

    /** The device that reported itself at a port, if it is still there. */
    static BlockPos check(Level level, BlockPos host, Map<PeripheralBlockEntity.Port, BlockPos> devices, PeripheralBlockEntity.Port port) {
        BlockPos pos = devices.get(port);
        return pos != null && level.isLoaded(pos) && level.getBlockEntity(pos) instanceof PeripheralBlockEntity device
                && device.port() == port && host.equals(device.hostPos()) ? pos : null;
    }
}
