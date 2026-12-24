package tactcraft.mod.block;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.registries.DeferredItem;
import tactcraft.emulator.SerialEvent;
import tactcraft.mod.Registry;
import tactcraft.mod.block.RadioModemBlock.Lamps;
import tactcraft.mod.power.MainsPower;
import tactcraft.mod.radio.Airwaves;
import tactcraft.radio.PacketModem.Activity;
import tactcraft.radio.PacketModem.Settings;

/** Connects a {@link tactcraft.radio.PacketModem} to its computer, its antenna and the mains. */
public final class RadioModemBlockEntity extends BlockEntity implements SerialPeer, MainsPower.Appliance {
    public static final int COAX_LENGTH = 32;
    /** Thin cable on 145 MHz, dB per block. */
    private static final double COAX_LOSS = 0.15;
    private static final double WATTS_ON_AIR = 5;
    private static final int CHECK_INTERVAL = 20;
    /** After a chunk loads, its power network needs a moment. */
    private static final int WAKE_PATIENCE = 100;
    /** It always talks to the computer at 9600 baud: 115200 / 9600. */
    private static final int DIVISOR = 12;

    private final MainsPower mains = MainsPower.of(this, this::demand);
    private End cable;
    private BlockPos antenna;
    private Settings settings = Settings.DEFAULT;
    private boolean kiss;
    private Airwaves.Station station;
    private int ticksSinceLoad;

    public RadioModemBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.RADIO_MODEM_ENTITY.get(), pos, state);
    }

    @Override
    public MainsPower mains() { return mains; }

    private double demand() { return station != null && station.activity() == Activity.TRANSMITTING ? 22 : 8; }

    public BlockPos antennaPos() { return antenna; }

    public Settings settings() { return settings; }

    /** @param pos an antenna that is free, or null */
    public void connectAntenna(BlockPos pos) {
        antenna = pos;
        close();  // opens again with the new antenna on the next tick
        changed();
    }

    /** Takes off one cable. Returns its item, or null when there is none. */
    DeferredItem<Item> pullCable() {
        if (antenna != null) {
            connectAntenna(null);
            return Registry.COAX_CABLE;
        }
        if (cable != null) {
            SerialPeer computer = SerialPeer.at(level, cable);
            if (computer != null) {
                computer.set(cable.port(), null);
            }
            set(0, null);
            return Registry.SERIAL_CABLE;
        }
        return null;
    }

    private void changed() {
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    Component describe() {
        if (station == null) {
            return Component.translatable("message.tactcraft.modem_off");
        }
        return Component.translatable("message.tactcraft." + (antenna == null ? "modem_no_antenna" : "modem_status"),
                String.format(Locale.ROOT, "%.3f", settings.mhz()), settings.baud(), settings.call());
    }

    void serverTick() {
        if (ticksSinceLoad < WAKE_PATIENCE) {
            ticksSinceLoad++;
        }
        if (level.getGameTime() % CHECK_INTERVAL == 0) {
            check();
        }
        if (!mains.isPresent()) {
            close();
            if (ticksSinceLoad >= WAKE_PATIENCE) {
                kiss = false;
            }
        } else if (station == null && (antenna == null || level.isLoaded(antenna))) {
            var kind = antenna == null ? null : AntennaBlock.antenna(level.getBlockState(antenna),
                    COAX_LOSS * Math.sqrt(antenna.distSqr(worldPosition)));
            station = Airwaves.of((ServerLevel) level).open(antenna == null ? worldPosition : antenna, kind, WATTS_ON_AIR, settings, kiss);
        }
        if (station != null) {
            work();
        }
        Lamps lamps = station == null ? Lamps.OFF : switch (station.activity()) {
            case IDLE -> Lamps.ON;
            case RECEIVING -> Lamps.RX;
            case TRANSMITTING -> Lamps.TX;
        };
        if (getBlockState().getValue(RadioModemBlock.LAMPS) != lamps) {
            level.setBlock(worldPosition, getBlockState().setValue(RadioModemBlock.LAMPS, lamps), Block.UPDATE_CLIENTS);
        }
    }

    private void work() {
        kiss = station.isKiss();
        if (!station.settings().equals(settings)) {
            settings = station.settings();
            setChanged();
        }
        List<SerialEvent> events = new ArrayList<>();
        for (byte[] part = station.poll(); part != null; part = station.poll()) {
            for (byte b : part) {
                events.add(SerialEvent.data(0, b & 0xFF, DIVISOR, SerialEvent.FORMAT_8N1));
            }
        }
        SerialPeer computer = SerialPeer.at(level, cable);
        if (computer != null && !events.isEmpty()) {
            computer.receive(cable.port(), events);
        }
    }

    /** Looks for cables whose other end is gone. */
    private void check() {
        if (antenna != null && level.isLoaded(antenna) && !(level.getBlockState(antenna).getBlock() instanceof AntennaBlock)) {
            connectAntenna(null);
            Cables.drop(level, worldPosition, Registry.COAX_CABLE);
        }
        if (cable != null && level.isLoaded(cable.pos())) {
            SerialPeer computer = SerialPeer.at(level, cable);
            if (computer == null || !new End(worldPosition, 0).equals(computer.cable(cable.port()))) {
                set(0, null);
            }
        }
    }

    private void close() {
        if (station != null) {
            settings = station.settings();
            kiss = station.isKiss();
            station.close();
            station = null;
        }
    }

    // ---- The serial port ----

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
    public int linesFrom(int port) { return station == null ? 0 : SerialEvent.DSR | SerialEvent.CTS; }

    @Override
    public void receive(int port, List<SerialEvent> events) {
        if (station == null) {
            return;
        }
        byte[] characters = new byte[events.size()];
        int count = 0;
        for (SerialEvent event : events) {
            if (event.kind() == SerialEvent.Kind.DATA) {
                boolean clean = event.divisor() == DIVISOR && event.format() == SerialEvent.FORMAT_8N1;
                characters[count++] = (byte) (clean ? event.value() : event.value() * 37 + event.divisor() | 0x80);
            }
        }
        if (count > 0) {
            station.send(Arrays.copyOf(characters, count));
        }
    }

    // ---- Life of the block ----

    @Override
    public void onLoad() {
        super.onLoad();
        mains.attach();
    }

    @Override
    public void setRemoved() {
        close();
        super.setRemoved();
        mains.detach();
    }

    private void saveCables(CompoundTag tag) {
        if (antenna != null) {
            tag.put("antenna", NbtUtils.writeBlockPos(antenna));
        }
        if (cable != null) {
            tag.put("computer", NbtUtils.writeBlockPos(cable.pos()));
            tag.putByte("port", (byte) cable.port());
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        saveCables(tag);
        tag.putDouble("mhz", settings.mhz());
        tag.putInt("baud", settings.baud());
        tag.putString("call", settings.call());
        tag.putBoolean("monitor", settings.monitor());
        tag.putBoolean("kiss", kiss);
        mains.save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        antenna = NbtUtils.readBlockPos(tag, "antenna").orElse(null);
        int port = tag.getByte("port");
        cable = port < 0 || port >= SerialPorts.MAX ? null
                : NbtUtils.readBlockPos(tag, "computer").map(pos -> new End(pos, port)).orElse(null);
        if (tag.contains("mhz")) {
            try {
                settings = new Settings(tag.getDouble("mhz"), tag.getInt("baud"), tag.getString("call"), tag.getBoolean("monitor"));
            } catch (IllegalArgumentException e) {
                settings = Settings.DEFAULT;
            }
            kiss = tag.getBoolean("kiss");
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
