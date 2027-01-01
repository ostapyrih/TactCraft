package tactcraft.mod.archive;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredItem;
import tactcraft.api.EthernetHost;
import tactcraft.api.EthernetSockets;
import tactcraft.api.SocketPlace;
import tactcraft.archive.ArchivePort.Kind;
import tactcraft.archive.ArchivePort;
import tactcraft.archive.FtpServer;
import tactcraft.archive.IpHost;
import tactcraft.archive.Library;
import tactcraft.archive.RepoServer;
import tactcraft.archive.Shelf;
import tactcraft.emulator.SerialEvent;
import tactcraft.mod.Config;
import tactcraft.mod.Registry;
import tactcraft.mod.block.RadioModemBlockEntity;
import tactcraft.mod.block.SerialDeviceBlockEntity;
import tactcraft.mod.block.SerialPeer;
import tactcraft.mod.power.MainsPower;
import tactcraft.mod.telephone.PhoneModemBlockEntity;
import tactcraft.mod.walkie.ChargerBlockEntity;

/** Connects an {@link ArchivePort} to its cable and the mains. */
public final class ArchiveBlockEntity extends SerialDeviceBlockEntity implements EthernetHost {
    private static final double IDLE_WATTS = 15, BUSY_WATTS = 25;
    /** At 9600 baud, in a twentieth of a second. */
    private static final int CHARACTERS = 48;

    static final Vec3 SERIAL = new Vec3(8, 7, 15.26), NETWORK = new Vec3(12, 7, 15.2);

    private final EthernetSockets network = EthernetSockets.create(this, List.of(new SocketPlace(NETWORK.x, NETWORK.y, NETWORK.z, Direction.SOUTH)),
            (socket, frames) -> {
                if (this.host != null) {
                    frames.forEach(this.host::receive);
                }
            });
    /** The network part, only while there is a library. */
    private IpHost host;
    private FtpServer server;
    private RepoServer repo;
    private int number;
    private ArchivePort port;
    private boolean on;

    public ArchiveBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.ENDER_ARCHIVE_ENTITY.get(), pos, state, new MainsPower.Inlet(4, 7, 15.2, MainsPower.Plug.DC_16));
    }

    @Override
    public Vec3 serialSocket() { return SERIAL; }

    /** It connects to a modem as well as to a computer. */
    @Override
    public DeferredItem<Item> cableItem() { return null; }

    @Override
    public boolean isService() { return true; }

    @Override
    protected double demand() { return port != null && (port.isBusy() || server.callers() + repo.callers() > 0) ? BUSY_WATTS : IDLE_WATTS; }

    @Override
    protected boolean isWorking() { return on && port != null; }

    /** A cable to a computer carries what a null modem carries. */
    @Override
    public int linesFrom(int number) {
        return !isWorking() ? 0 : SerialEvent.CTS | (port.isReady() ? SerialEvent.DSR | SerialEvent.DCD : 0);
    }

    @Override
    protected void receive(byte[] characters) { port.receive(characters); }

    void serverTick() {
        if (isCheckTime(this)) {
            checkSerial();
        }
        boolean mains = mains().isPresent();
        if (mains != on) {
            on = mains;
            level.setBlock(worldPosition, getBlockState().setValue(ArchiveBlock.ON, on), Block.UPDATE_CLIENTS);
            if (!on && port != null) {
                port.reset();
                host.reset();
            }
        }
        if (on && port == null) {
            Library library = Archive.library();
            if (library != null) {
                host = new IpHost(card(), number);
                Shelf shelf = shelf();
                server = new FtpServer(host, library, shelf);
                repo = new RepoServer(host, library, shelf, Publishing.INSTANCE);
                port = new ArchivePort(library, shelf, System::currentTimeMillis, Config.ARCHIVE_UPLOADS, Publishing.INSTANCE);
            }
        }
        if (isWorking()) {
            work();
        }
    }

    /** What it keeps of GitHub. It belongs to the place, as the block has nothing in it when somebody carries it away. */
    private Shelf shelf() {
        String place = level.dimension().location().toString().replaceAll("[^a-z0-9_-]", "_");
        return Archive.catalog() == null ? null : Archive.catalog().shelf(place.substring(0, Math.min(place.length(), 60)) + "_" + worldPosition.getX()
                + "_" + worldPosition.getY() + "_" + worldPosition.getZ());
    }

    void clearShelf() {
        Shelf shelf = shelf();
        if (shelf != null) {
            shelf.clear();
        }
    }

    /** An address that no factory gives out, the same one always at this place. */
    private byte[] card() {
        long place = (worldPosition.asLong() * 31 + level.dimension().location().hashCode()) * 0x9E3779B97F4A7C15L;
        byte[] card = Arrays.copyOf(ByteBuffer.allocate(8).putLong(place).array(), 6);
        card[0] = 2;
        return card;
    }

    private void useNetwork() {
        network.tick();
        if (network.link(0) != EthernetSockets.Link.GOOD) {
            host.reset();
            return;
        }
        host.tick();
        server.tick();
        repo.tick();
        network.send(0, host.takeFrames());
        if (host.saved() != number) {
            number = host.saved();
            setChanged();
        }
    }

    @Override
    public EthernetSockets ethernetSockets() { return network; }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        network.save(tag);
        tag.putInt("number", number);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        network.load(tag);
        number = tag.getInt("number");
    }

    private void work() {
        useNetwork();
        SerialPeer peer = SerialPeer.at(level, cable(0));
        int lines = peer == null ? 0 : peer.linesFrom(cable(0).port());
        boolean modem = peer instanceof PhoneModemBlockEntity || peer instanceof ChargerBlockEntity;
        boolean radio = peer instanceof RadioModemBlockEntity;
        Kind kind = peer == null || (modem || radio) && (lines & SerialEvent.DSR) == 0 ? Kind.NOTHING
                : modem ? Kind.TELEPHONE : radio ? Kind.RADIO : Kind.COMPUTER;
        port.tick(kind, (lines & SerialEvent.DCD) != 0);
        if (kind != Kind.NOTHING && (kind == Kind.COMPUTER || (lines & SerialEvent.CTS) != 0)) {
            send(port.takeOutput(CHARACTERS));
        }
    }

    Component describe() {
        SerialPeer peer = isWorking() ? SerialPeer.at(level, cable(0)) : null;
        String way = peer instanceof RadioModemBlockEntity ? "radio" : peer instanceof PhoneModemBlockEntity || peer instanceof ChargerBlockEntity ? "telephone" : null;
        return way == null ? describeState() : describeState().append(". ").append(Component.translatable("message.tactcraft.archive_by_" + way));
    }

    private MutableComponent describeState() {
        String state = !on ? "off" : port == null ? "broken" : cable(0) == null ? "no_cable" : port.isSending() ? "copying" : port.isBusy() ? "busy" : "ready";
        Library library = Archive.library();
        int programs = library == null ? 0 : library.programs().size() + (Archive.catalog() == null ? 0 : Archive.catalog().programs().size());
        if (isWorking() && host.number() > 0) {
            MutableComponent ftp = Component.translatable("message.tactcraft.archive_network", host.number());
            return state.equals("no_cable") ? ftp : Component.translatable("message.tactcraft.archive_" + state, programs).append(". ").append(ftp);
        }
        return Component.translatable("message.tactcraft.archive_" + state, programs);
    }

    boolean pullCable() { return pullSerial(); }
}
