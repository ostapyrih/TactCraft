package tactcraft.mod.radio;

import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredItem;
import tactcraft.mod.Registry;
import tactcraft.mod.block.AntennaBlock;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.SerialDeviceBlockEntity;
import tactcraft.mod.power.MainsPower;
import tactcraft.radio.Antenna;
import tactcraft.radio.Point;

/** A device on the mains with cables to one or two antennas, and maybe one to a computer. */
public abstract class RadioDeviceBlockEntity extends SerialDeviceBlockEntity {
    public static final int COAX_LENGTH = 32;
    /** After a chunk loads, its power network needs a moment. */
    private static final int WAKE_PATIENCE = 100;
    /** Without an antenna only somebody in the same room hears it. */
    private static final double NO_ANTENNA_DB = -40;

    /** All that are loaded on the server, to know which antennas are in use. */
    private static final Set<RadioDeviceBlockEntity> LOADED = Collections.newSetFromMap(new IdentityHashMap<>());

    private final List<Vec3> sockets;
    /** Where its serial port is, or null. */
    private final Vec3 serial;
    private final BlockPos[] antennas;
    private int ticksSinceLoad;

    /**
     * @param serial the serial port in pixels of the model that faces north, or null
     * @param sockets those for the antennas
     */
    protected RadioDeviceBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, MainsPower.Inlet inlet, Vec3 serial, Vec3... sockets) {
        super(type, pos, state, inlet);
        this.serial = serial;
        this.sockets = List.of(sockets);
        antennas = new BlockPos[sockets.length];
    }

    public List<Vec3> sockets() { return sockets; }

    @Override
    public Vec3 serialSocket() { return serial; }

    @Override
    public boolean hasPorts() { return serial != null; }

    /** Position of an antenna, or null. */
    public BlockPos antennaPos(int socket) { return antennas[socket]; }

    /** Whether an antenna of this kind makes sense here. */
    public boolean takes(AntennaBlock.Kind kind) { return !kind.isCell(); }

    /** The first socket without a cable, or -1. */
    public int freeSocket() {
        for (int i = 0; i < antennas.length; i++) {
            if (antennas[i] == null) {
                return i;
            }
        }
        return -1;
    }

    /** What to tell somebody who has just connected an antenna. */
    public String connectedMessage(int socket) { return "connected"; }

    public static boolean isTaken(Level level, BlockPos antenna) {
        return LOADED.stream().anyMatch(device -> device.getLevel() == level && Arrays.asList(device.antennas).contains(antenna));
    }

    /** @param pos an antenna that is free, or null */
    public void connectAntenna(int socket, BlockPos pos) {
        antennas[socket] = pos == null ? null : pos.immutable();
        close();  // opens again with the new antenna on the next tick
        changed();
    }

    /** The antenna in a socket, or null. */
    protected Mount mount(int socket) { return antennas[socket] == null ? null : Mount.of(level, antennas[socket], worldPosition); }

    protected Antenna antenna(Mount mount, double mhz) { return mount == null ? Antenna.whip(NO_ANTENNA_DB, mhz) : mount.antenna(mhz); }

    protected Point point(Mount mount) { return mount == null ? Airwaves.point(worldPosition) : mount.point(); }

    /** Whether all antennas can be looked at. */
    protected boolean isReady() {
        for (BlockPos antenna : antennas) {
            if (antenna != null && !level.isLoaded(antenna)) {
                return false;
            }
        }
        return true;
    }

    /** Whether missing power is really missing and not only late. */
    protected boolean isSettled() { return ticksSinceLoad >= WAKE_PATIENCE; }

    /** Stops working with the radio. */
    protected abstract void close();

    /** Takes off one cable. Returns its item, or null when there is none. */
    public DeferredItem<Item> pullCable() {
        for (int i = antennas.length - 1; i >= 0; i--) {
            if (antennas[i] != null) {
                connectAntenna(i, null);
                return Registry.COAX_CABLE;
            }
        }
        return pullSerial() ? Registry.SERIAL_CABLE : null;
    }

    protected void serverTick() {
        if (ticksSinceLoad < WAKE_PATIENCE) {
            ticksSinceLoad++;
        }
        if (isCheckTime(this)) {
            for (int i = 0; i < antennas.length; i++) {
                if (antennas[i] != null && level.isLoaded(antennas[i]) && !(level.getBlockState(antennas[i]).getBlock() instanceof AntennaBlock)) {
                    connectAntenna(i, null);
                    Cables.drop(level, worldPosition, Registry.COAX_CABLE);
                }
            }
            checkSerial();
        }
    }

    @Override
    protected void receive(byte[] characters) { }

    @Override
    public void onLoad() {
        super.onLoad();
        if (!level.isClientSide) {
            LOADED.add(this);
        }
    }

    @Override
    public void setRemoved() {
        LOADED.remove(this);
        if (!level.isClientSide) {
            close();
        }
        super.setRemoved();
    }

    private static String key(int socket) { return socket == 0 ? "antenna" : "antenna" + socket; }

    @Override
    protected void saveCables(CompoundTag tag) {
        super.saveCables(tag);
        for (int i = 0; i < antennas.length; i++) {
            if (antennas[i] != null) {
                tag.put(key(i), NbtUtils.writeBlockPos(antennas[i]));
            }
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        for (int i = 0; i < antennas.length; i++) {
            antennas[i] = NbtUtils.readBlockPos(tag, key(i)).orElse(null);
        }
    }
}
