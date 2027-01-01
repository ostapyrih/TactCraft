package tactcraft.mod.block;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.Registry;
import tactcraft.mod.block.RadioModemBlock.Lamps;
import tactcraft.mod.power.MainsPower;
import tactcraft.mod.radio.Airwaves;
import tactcraft.mod.radio.Mount;
import tactcraft.mod.radio.RadioDeviceBlockEntity;
import tactcraft.radio.PacketModem.Activity;
import tactcraft.radio.PacketModem.Settings;

/** Connects a {@link tactcraft.radio.PacketModem} to its computer, its antenna and the mains. */
public final class RadioModemBlockEntity extends RadioDeviceBlockEntity {
    private static final double WATTS_ON_AIR = 5;

    private Settings settings = Settings.DEFAULT;
    private boolean kiss;
    private boolean switchedOff;
    private Airwaves.Station station;

    public RadioModemBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.RADIO_MODEM_ENTITY.get(), pos, state, new MainsPower.Inlet(3, 2, 13, MainsPower.Plug.DC_12),
                new Vec3(11, 2, 13), new Vec3(6.5, 2, 13));
    }

    @Override
    protected double demand() { return switchedOff ? 0 : station != null && station.activity() == Activity.TRANSMITTING ? 22 : 8; }

    public BlockPos antennaPos() { return antennaPos(0); }

    public Settings settings() { return settings; }

    /** @param pos an antenna that is free, or null */
    public void connectAntenna(BlockPos pos) { connectAntenna(0, pos); }

    void togglePower() {
        switchedOff = !switchedOff;
        setChanged();
    }

    Component describe() {
        if (switchedOff) {
            return Component.translatable("message.tactcraft.modem_switched_off");
        }
        if (station == null) {
            return Component.translatable("message.tactcraft.modem_off");
        }
        return Component.translatable("message.tactcraft." + (antennaPos() == null ? "modem_no_antenna" : "modem_status"),
                String.format(Locale.ROOT, "%.3f", settings.mhz()), settings.baud(), settings.call());
    }

    @Override
    protected void serverTick() {
        super.serverTick();
        if (switchedOff || !mains().isPresent()) {
            close();
            if (switchedOff || isSettled()) {
                kiss = false;
            }
        } else if (station == null && isReady()) {
            Mount mount = mount(0);
            station = Airwaves.of((ServerLevel) level).open(mount == null ? worldPosition : mount.pos(),
                    mount == null ? null : mount.antenna(settings.mhz()), WATTS_ON_AIR, settings, kiss);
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

    @Override
    protected void close() {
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
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putDouble("mhz", settings.mhz());
        tag.putInt("baud", settings.baud());
        tag.putString("call", settings.call());
        tag.putBoolean("monitor", settings.monitor());
        tag.putBoolean("kiss", kiss);
        tag.putBoolean("switched_off", switchedOff);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        switchedOff = tag.getBoolean("switched_off");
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
