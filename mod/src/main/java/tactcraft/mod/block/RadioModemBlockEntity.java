package tactcraft.mod.block;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.registries.DeferredItem;
import tactcraft.mod.Registry;
import tactcraft.mod.block.RadioModemBlock.Lamps;
import tactcraft.mod.power.MainsPower;
import tactcraft.mod.radio.Airwaves;
import tactcraft.radio.PacketModem.Activity;
import tactcraft.radio.PacketModem.Settings;

/** Connects a {@link tactcraft.radio.PacketModem} to its computer, its antenna and the mains. */
public final class RadioModemBlockEntity extends SerialDeviceBlockEntity {
    public static final int COAX_LENGTH = 32;
    /** Thin cable on 145 MHz, dB per block. */
    private static final double COAX_LOSS = 0.15;
    private static final double WATTS_ON_AIR = 5;
    /** After a chunk loads, its power network needs a moment. */
    private static final int WAKE_PATIENCE = 100;

    private BlockPos antenna;
    private Settings settings = Settings.DEFAULT;
    private boolean kiss;
    private Airwaves.Station station;
    private int ticksSinceLoad;

    public RadioModemBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.RADIO_MODEM_ENTITY.get(), pos, state, new MainsPower.Inlet(3, 2, 13, MainsPower.Plug.FLAT));
    }

    @Override
    protected double demand() { return station != null && station.activity() == Activity.TRANSMITTING ? 22 : 8; }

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
        return pullSerial() ? Registry.SERIAL_CABLE : null;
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
        if (isCheckTime(this)) {
            check();
        }
        if (!mains().isPresent()) {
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
        for (byte[] part = station.poll(); part != null; part = station.poll()) {
            send(part);
        }
    }

    /** Looks for cables whose other end is gone. */
    private void check() {
        if (antenna != null && level.isLoaded(antenna) && !(level.getBlockState(antenna).getBlock() instanceof AntennaBlock)) {
            connectAntenna(null);
            Cables.drop(level, worldPosition, Registry.COAX_CABLE);
        }
        checkSerial();
    }

    private void close() {
        if (station != null) {
            settings = station.settings();
            kiss = station.isKiss();
            station.close();
            station = null;
        }
    }

    @Override
    protected boolean isWorking() { return station != null; }

    @Override
    protected void receive(byte[] characters) { station.send(characters); }

    @Override
    public void setRemoved() {
        close();
        super.setRemoved();
    }

    @Override
    protected void saveCables(CompoundTag tag) {
        super.saveCables(tag);
        if (antenna != null) {
            tag.put("antenna", NbtUtils.writeBlockPos(antenna));
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putDouble("mhz", settings.mhz());
        tag.putInt("baud", settings.baud());
        tag.putString("call", settings.call());
        tag.putBoolean("monitor", settings.monitor());
        tag.putBoolean("kiss", kiss);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        antenna = NbtUtils.readBlockPos(tag, "antenna").orElse(null);
        if (tag.contains("mhz")) {
            try {
                settings = new Settings(tag.getDouble("mhz"), tag.getInt("baud"), tag.getString("call"), tag.getBoolean("monitor"));
            } catch (IllegalArgumentException e) {
                settings = Settings.DEFAULT;
            }
            kiss = tag.getBoolean("kiss");
        }
    }
}
