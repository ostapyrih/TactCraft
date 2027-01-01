package tactcraft.mod.block;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.registries.DeferredItem;
import tactcraft.api.SerialHost;
import tactcraft.emulator.SerialEvent;
import tactcraft.mod.Registry;

/** Something with serial ports: a computer, or a device that one can be connected to. */
public interface SerialPeer {
    /** The other end of a cable. */
    record End(BlockPos pos, int port) { }

    /** The cable that fits, or null when any does, as at a computer. */
    default DeferredItem<Item> cableItem() { return Registry.SERIAL_CABLE; }

    /** Whether it only answers. Two of those have nothing to say to each other. */
    default boolean isService() { return false; }

    BlockPos position();

    boolean hasPorts();

    /** The first port without a cable, or -1. */
    int free();

    /** What people call a port: 1 for COM1. 0 when it is the only one. */
    int number(int port);

    /** The other end of the cable in a port, or null. */
    End cable(int port);

    /** Puts one end of a cable into a port, or pulls it out with null. */
    void set(int port, End end);

    /** Takes what the other end has sent, as it left there. */
    void receive(int port, List<SerialEvent> events);

    /** The lines that the other end sees, as in the modem status register. */
    int linesFrom(int port);

    /** The serial ports of a block, or null. */
    static SerialPeer of(BlockEntity entity) {
        return entity instanceof ServerRackBlockEntity rack ? rack.serialPorts() : entity instanceof ComputerHost computer ? computer.serial() : entity instanceof SerialPeer peer ? peer
                : entity instanceof SerialHost host ? (ForeignSerial) host.serialSocket() : null;
    }

    static SerialPeer at(Level level, End end) {
        return end != null && level.isLoaded(end.pos) ? of(level.getBlockEntity(end.pos)) : null;
    }

    /** Connects two free ports. */
    static void connect(SerialPeer a, int portA, SerialPeer b, int portB) {
        a.set(portA, new End(b.position(), portB));
        b.set(portB, new End(a.position(), portA));
    }
}
