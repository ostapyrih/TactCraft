package tactcraft.mod.mobile;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.SerialDeviceBlockEntity;
import tactcraft.mod.power.Backup;
import tactcraft.mod.power.MainsPower;
import tactcraft.mod.telephone.ExchangeSockets;
import tactcraft.mod.telephone.Lines;
import tactcraft.mod.telephone.TrunkEnd;
import tactcraft.mod.telephone.Wire;
import tactcraft.mod.telephone.WirePoint;
import tactcraft.mod.telephone.Wires;

/** A rack of the mobile network: trunks and a computer at the back, and a cord for the mains. */
abstract class RackBlockEntity extends SerialDeviceBlockEntity implements TrunkEnd {
    static final double BACK = 15;
    private static final Vec3 SERIAL = new Vec3(4, 3, BACK);

    /**
     * What a trunk leads to.
     *
     * @param dishes the radio links on the way
     */
    record Peer(BlockPos pos, List<BlockPos> dishes) { }

    private final Wires wires = new Wires();
    private final int trunks;
    final Map<Integer, Peer> peers = new TreeMap<>();
    private final Backup backup = new Backup(this);
    private boolean on;

    RackBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, int trunks) {
        super(type, pos, state, new MainsPower.Inlet(12, 3, BACK));
        this.trunks = trunks;
    }

    public boolean isOn() { return on; }

    @Override
    protected boolean isWorking() { return on; }

    @Override
    public Vec3 serialSocket() { return SERIAL; }

    @Override
    public Wires wires() { return wires; }

    @Override
    public int choose(Wire wire, int pointed, WirePoint from) {
        if (wire == Wire.TRUNK) {
            for (int port = 0; port < trunks; port++) {
                if (wires.get(port) == null) {
                    return port;
                }
            }
        }
        return -1;
    }

    @Override
    public Core through(int port, int core) { return null; }

    @Override
    public Socket socket(int port) {
        Direction facing = getBlockState().getValue(RackBlock.FACING);
        return new Socket(ExchangeSockets.place(facing, 8, 3, BACK), facing.getOpposite(), true);
    }

    @Override
    public void wiresChanged() { changed(); }

    @Override
    public void setPeer(int port, BlockPos pos, List<BlockPos> dishes) {
        if (pos == null) {
            peers.remove(port);
        } else {
            peers.put(port, new Peer(pos, List.copyOf(dishes)));
        }
        changed();
    }

    public boolean isPeer(BlockPos pos) { return peers.values().stream().anyMatch(peer -> peer.pos.equals(pos)); }

    /** Without what the batteries take, W. */
    abstract double load();

    @Override
    protected final double demand() { return load() + backup.chargingWatts(); }

    final boolean isOnBattery() { return backup.isOnBattery(); }

    /** Power came or went. */
    abstract void switched(boolean on);

    abstract void work();

    abstract Component describe();

    final void serverTick() {
        if (isCheckTime(this)) {
            checkSerial();
        }
        if (on != backup.tick(mains().isPresent(), load())) {
            on = !on;
            switched(on);
            level.setBlock(worldPosition, getBlockState().setValue(RackBlock.ON, on), Block.UPDATE_CLIENTS);
        }
        if (on) {
            work();
        }
    }

    /** Takes off the serial cable, or the newest trunk. */
    void unscrew(Player player, boolean serial) {
        if (serial && pullSerial()) {
            Cables.click(level, worldPosition, 0.8F);
            player.getInventory().placeItemBackInInventory(Registry.SERIAL_CABLE.toStack());
            return;
        }
        for (int port = trunks - 1; port >= 0; port--) {
            if (Lines.unscrew(player, this, port)) {
                return;
            }
        }
        if (!serial) {
            unscrew(player, cable(0) != null);
        }
    }

    void dismantle() {
        Lines.dismantle(this);
        if (pullSerial()) {
            Block.popResource(level, worldPosition, new ItemStack(Registry.SERIAL_CABLE.get()));
        }
    }

    @Override
    protected void saveCables(CompoundTag tag) {
        super.saveCables(tag);
        wires.save(tag);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ListTag list = new ListTag();
        peers.forEach((port, peer) -> {
            CompoundTag entry = new CompoundTag();
            entry.putByte("port", (byte) (int) port);
            entry.put("to", NbtUtils.writeBlockPos(peer.pos));
            entry.putLongArray("dishes", peer.dishes.stream().map(BlockPos::asLong).toList());
            list.add(entry);
        });
        tag.put("peers", list);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        wires.load(tag);
        peers.clear();
        for (Tag element : tag.getList("peers", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) element;
            NbtUtils.readBlockPos(entry, "to").ifPresent(pos -> peers.put((int) entry.getByte("port"),
                    new Peer(pos, Arrays.stream(entry.getLongArray("dishes")).mapToObj(BlockPos::of).toList())));
        }
    }
}
