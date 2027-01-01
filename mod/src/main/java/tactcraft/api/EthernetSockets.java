package tactcraft.api;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.ethernet.ForeignEthernet;

/**
 * RJ-45 sockets for the twisted pair cable (10BASE-T). As with every card, the other end goes into a hub.
 *
 * <p>Frames go from the destination address to the last byte of data, 14 to 1514 bytes, without preamble and checksum. Each
 * network carries ten megabits a second for all together, what is more gets lost. A device with an address of its own should
 * take a locally administered one, with a first byte of 02.
 *
 * <p>The block entity hands on {@link #tick}, {@link #save} and {@link #load}, the block {@link #use} and {@link #remove}. All but
 * {@link #load} are for the server only.
 */
public interface EthernetSockets {
    int MOST = 8, SMALLEST_FRAME = 14, LARGEST_FRAME = 1514;

    enum Link {
        NO_CABLE,
        /** The hub at the other end has no power. */
        HUB_OFF,
        /** The hubs form a ring, or there are more than four in a row. */
        BAD_NETWORK,
        GOOD
    }

    /** The electronics behind the sockets. */
    interface Device {
        /** All frames on the network of a socket, also those for others. Called from {@link EthernetSockets#tick}. */
        void received(int socket, List<byte[]> frames);

        default void cablesChanged() { }
    }

    /**
     * The mod places the sockets on the back of the block and draws them. The block entity has to be an {@link EthernetHost}.
     *
     * @param count up to {@link #MOST}
     */
    static EthernetSockets create(BlockEntity owner, int count, Device device) { return new ForeignEthernet(owner, count, device); }

    /** For a block whose own model shows the sockets. @param places one for each socket, up to {@link #MOST} */
    static EthernetSockets create(BlockEntity owner, List<SocketPlace> places, Device device) { return new ForeignEthernet(owner, places, device); }

    List<SocketPlace> places();

    Link link(int socket);

    /** Whether two sockets with a good link are on the same network. Whoever passes frames on between those makes a ring. */
    boolean areJoined(int a, int b);

    /** Lost when the link is not good. */
    void send(int socket, List<byte[]> frames);

    /** Bytes in frames since the block was placed. */
    long bytesReceived(int socket);

    long bytesSent(int socket);

    /**
     * A click on the block with an item.
     *
     * @param where the point in the world; the nearest socket counts
     * @return false when it is no business of the sockets: not a network cable, or a screwdriver and no cable there
     */
    boolean use(Player player, ItemStack stack, Vec3 where);

    void tick();

    /** The block is gone: the cables fall out. */
    void remove();

    void save(CompoundTag tag);

    void load(CompoundTag tag);
}
