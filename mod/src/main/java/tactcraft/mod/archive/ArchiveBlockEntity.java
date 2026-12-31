package tactcraft.mod.archive;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredItem;
import tactcraft.archive.ArchivePort;
import tactcraft.archive.ArchivePort.Kind;
import tactcraft.archive.Library;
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
public final class ArchiveBlockEntity extends SerialDeviceBlockEntity {
    private static final double IDLE_WATTS = 15, BUSY_WATTS = 25;
    /** At 9600 baud, in a twentieth of a second. */
    private static final int CHARACTERS = 48;

    private ArchivePort port;
    private boolean on;

    public ArchiveBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.ENDER_ARCHIVE_ENTITY.get(), pos, state, new MainsPower.Inlet(4, 7, 15.2));
    }

    @Override
    public Vec3 serialSocket() { return new Vec3(8, 7, 15.26); }

    /** It connects to a modem as well as to a computer. */
    @Override
    public DeferredItem<Item> cableItem() { return null; }

    @Override
    protected double demand() { return port != null && port.isBusy() ? BUSY_WATTS : IDLE_WATTS; }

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
            }
        }
        if (on && port == null) {
            Library library = Archive.library();
            if (library != null) {
                port = new ArchivePort(library, Archive.catalog(), System::currentTimeMillis, Config.ARCHIVE_UPLOADS);
            }
        }
        if (isWorking()) {
            work();
        }
    }

    private void work() {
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
        String state = !isWorking() ? "off" : cable(0) == null ? "no_cable" : port.isSending() ? "copying" : port.isBusy() ? "busy" : "ready";
        Library library = Archive.library();
        return Component.translatable("message.tactcraft.archive_" + state, library == null ? 0 : library.programs().size());
    }

    boolean pullCable() { return pullSerial(); }
}
