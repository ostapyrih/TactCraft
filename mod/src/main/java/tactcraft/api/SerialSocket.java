package tactcraft.api;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import tactcraft.mod.block.ForeignSerial;

/**
 * A serial port with 25 pins, for the serial cable. A program on the computer finds the device at its COM port, 9600 baud, 8
 * data bits, no parity, 1 stop bit. At any other setting both sides read rubbish, as in reality.
 *
 * <p>The block entity hands on {@link #tick}, {@link #save} and {@link #load}, the block {@link #use} and {@link #remove}. All but
 * {@link #load} are for the server only.
 */
public interface SerialSocket {
    /** The electronics behind the socket. */
    interface Device {
        /** The computer has sent this. It comes in pieces: collect it until the end of a line. */
        void received(byte[] characters);

        /** Whether it has power and listens. A program sees it as the lines DSR and CTS. */
        default boolean isReady() { return true; }

        /** A cable was put in or taken out, or what was at its other end is gone. */
        default void cableChanged() { }
    }

    /** The mod places the socket on the back of the block and draws it. The block entity has to be a {@link SerialHost}. */
    static SerialSocket create(BlockEntity owner, Device device) { return new ForeignSerial(owner, null, device); }

    /** For a block whose own model shows the socket. */
    static SerialSocket create(BlockEntity owner, SocketPlace place, Device device) { return new ForeignSerial(owner, place, device); }

    SocketPlace place();

    boolean isConnected();

    /** Whether a program at the other end has opened its port (line DTR). */
    boolean isComputerReady();

    /** Lost when there is no computer that runs. */
    void send(byte[] characters);

    /** A click on the block with an item. Returns false when it is no business of the socket: not a serial cable, or a screwdriver and no cable. */
    boolean use(Player player, ItemStack stack);

    void tick();

    /** The block is gone: the cable falls out. */
    void remove();

    void save(CompoundTag tag);

    void load(CompoundTag tag);
}
