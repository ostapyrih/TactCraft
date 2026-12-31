package tactcraft.mod.block;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import tactcraft.emulator.SerialEvent;
import tactcraft.mod.power.MainsPower;

/** A device with one serial port for a computer, which always talks at 9600 baud, and a cord for the mains. */
public abstract class SerialDeviceBlockEntity extends BlockEntity implements SerialPeer, MainsPower.Appliance {
    private static final int CHECK_INTERVAL = 20;
    /** 115200 / 9600. */
    private static final int DIVISOR = 12;

    private final MainsPower mains;
    private End cable;

    /** @param inlet null for a device without a cord */
    protected SerialDeviceBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, MainsPower.Inlet inlet) {
        super(type, pos, state);
        mains = inlet == null ? MainsPower.none() : MainsPower.of(this, this::demand, inlet);
    }

    /** Where the serial port is in pixels of the model that faces north; null when somebody else draws the cable. */
    public Vec3 serialSocket() { return null; }

    /** What it takes from the mains, W. */
    protected abstract double demand();

    /** Whether it listens to its computer. */
    protected abstract boolean isWorking();

    protected abstract void receive(byte[] characters);

    @Override
    public MainsPower mains() { return mains; }

    protected void changed() {
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    protected static boolean isCheckTime(BlockEntity entity) { return entity.getLevel().getGameTime() % CHECK_INTERVAL == 0; }

    /** Looks whether the other end of the cable is gone. */
    protected void checkSerial() {
        if (cable != null && level.isLoaded(cable.pos())) {
            SerialPeer computer = SerialPeer.at(level, cable);
            if (computer == null || !new End(worldPosition, 0).equals(computer.cable(cable.port()))) {
                set(0, null);
            }
        }
    }

    /** Takes the cable off at both ends. Returns false when there is none. */
    protected boolean pullSerial() {
        if (cable == null) {
            return false;
        }
        SerialPeer computer = SerialPeer.at(level, cable);
        if (computer != null) {
            computer.set(cable.port(), null);
        }
        set(0, null);
        return true;
    }

    protected void send(byte[] characters) {
        SerialPeer computer = SerialPeer.at(level, cable);
        if (computer != null && characters.length > 0) {
            computer.receive(cable.port(), events(characters));
        }
    }

    static List<SerialEvent> events(byte[] characters) {
        List<SerialEvent> events = new ArrayList<>(characters.length);
        for (byte b : characters) {
            events.add(SerialEvent.data(0, b & 0xFF, DIVISOR, SerialEvent.FORMAT_8N1));
        }
        return events;
    }

    /** What arrives at a device: rubbish when the computer talks at another speed. */
    static byte[] characters(List<SerialEvent> events) { return characters(events, DIVISOR); }

    static byte[] characters(List<SerialEvent> events, int divisor) {
        byte[] characters = new byte[events.size()];
        int count = 0;
        for (SerialEvent event : events) {
            if (event.kind() == SerialEvent.Kind.DATA) {
                boolean clean = event.divisor() == divisor && event.format() == SerialEvent.FORMAT_8N1;
                characters[count++] = (byte) (clean ? event.value() : event.value() * 37 + event.divisor() | 0x80);
            }
        }
        return Arrays.copyOf(characters, count);
    }

    /** For a device with a speed of its own. */
    protected void send(List<SerialEvent> events) {
        SerialPeer computer = SerialPeer.at(level, cable);
        if (computer != null && !events.isEmpty()) {
            computer.receive(cable.port(), events);
        }
    }

    @Override
    public BlockPos position() { return worldPosition; }

    @Override
    public boolean hasPorts() { return true; }

    @Override
    public int free() { return cable == null ? 0 : -1; }

    @Override
    public int number(int port) { return 0; }

    @Override
    public End cable(int port) { return port == 0 ? cable : null; }

    @Override
    public void set(int port, End end) {
        cable = end;
        changed();
    }

    @Override
    public int linesFrom(int port) { return isWorking() ? SerialEvent.DSR | SerialEvent.CTS : 0; }

    @Override
    public void receive(int port, List<SerialEvent> events) {
        if (!isWorking()) {
            return;
        }
        byte[] characters = characters(events);
        if (characters.length > 0) {
            receive(characters);
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        mains.attach();
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        mains.detach();
    }

    /** What the client needs too. */
    protected void saveCables(CompoundTag tag) {
        if (cable != null) {
            tag.put("computer", NbtUtils.writeBlockPos(cable.pos()));
            tag.putInt("port", cable.port());
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        saveCables(tag);
        tag.putBoolean("on_disk", true);
        mains.save(tag);
    }

    /** On the client only what {@link #saveCables} has saved. */
    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        int port = tag.getInt("port");
        cable = port < 0 || port >= ServerRackBlockEntity.PORTS ? null
                : NbtUtils.readBlockPos(tag, "computer").map(pos -> new End(pos, port)).orElse(null);
        if (tag.contains("on_disk")) {
            mains.load(tag);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveCables(tag);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
