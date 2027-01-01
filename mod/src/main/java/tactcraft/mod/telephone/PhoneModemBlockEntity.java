package tactcraft.mod.telephone;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredItem;
import tactcraft.api.CallEvent;
import tactcraft.emulator.SerialEvent;
import tactcraft.mod.Registry;
import tactcraft.mod.block.SerialDeviceBlockEntity;
import tactcraft.mod.block.SerialPeer;
import tactcraft.mod.network.ModemSoundPayload;
import tactcraft.mod.power.MainsPower;
import tactcraft.telephone.Modem;
import tactcraft.telephone.Tone;

/** Connects a {@link Modem} to its computer, its telephone line and the mains. */
public final class PhoneModemBlockEntity extends SerialDeviceBlockEntity implements LineDevice {
    private static final double IDLE_WATTS = 4, BUSY_WATTS = 6;
    /** After a chunk loads, its power network needs a moment. */
    private static final int WAKE_PATIENCE = 100;
    /** While the speaker plays, clients hear so every second. */
    private static final int REPEAT = 20;
    public static final int HEARD = 12;

    private final Line line = new Line(this);
    private final Modem modem = new Modem();
    private boolean on;
    private boolean started;
    private boolean switchedOff;
    private boolean offHook;
    /** Whether it has answered. Then the other side pays. */
    private boolean incoming;
    private final CallMeter meter = new CallMeter();
    private Tone heard = Tone.OFF;
    private int ticksSinceLoad;

    public PhoneModemBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.PHONE_MODEM_ENTITY.get(), pos, state, new MainsPower.Inlet(12.6, 1.7, 13, MainsPower.Plug.DC_12));
    }

    @Override
    public Line link() { return line; }

    @Override
    public Socket socket(int port) {
        Direction facing = getBlockState().getValue(PhoneModemBlock.FACING);
        return new Socket(ExchangeSockets.place(facing, 3.7, 1.7, 13.3), facing.getOpposite(), true);
    }

    @Override
    public boolean isOffHook() { return on && modem.isOffHook(); }

    /** The modem when it is switched on, or null. */
    Modem modem() { return on ? modem : null; }

    boolean isWhistling() { return on && modem.isWhistling(); }

    public boolean hasCarrier() { return on && modem.hasCarrier(); }

    @Override
    protected double demand() { return switchedOff ? 0 : modem.isOffHook() ? BUSY_WATTS : IDLE_WATTS; }

    @Override
    protected boolean isWorking() { return on; }

    @Override
    protected void receive(byte[] characters) {
        modem.receive(characters);
        setChanged();
    }

    @Override
    public int linesFrom(int port) {
        return !on ? 0 : SerialEvent.DSR | (modem.isReady() ? SerialEvent.CTS : 0) | (modem.hasCarrier() ? SerialEvent.DCD : 0)
                | (modem.isRinging() ? SerialEvent.RI : 0);
    }

    void serverTick() {
        line.check();
        if (isCheckTime(this)) {
            checkSerial();
        }
        takePower();
        if (on) {
            work();
        }
        meter();
        speak();
        if (isOffHook()) {
            Lines.wake(level, exchangePos());
        }
    }

    void togglePower() {
        switchedOff = !switchedOff;
        setChanged();
    }

    private void takePower() {
        if (ticksSinceLoad < WAKE_PATIENCE) {
            ticksSinceLoad++;
        }
        boolean mains = !switchedOff && mains().isPresent();
        if (!mains && (switchedOff || ticksSinceLoad >= WAKE_PATIENCE) && started) {
            started = false;
            modem.start();  // forgets what was not stored
            setChanged();
        }
        started |= mains;
        if (mains != on) {
            on = mains;
            level.setBlock(worldPosition, getBlockState().setValue(PhoneModemBlock.ON, on), Block.UPDATE_CLIENTS);
        }
    }

    private void work() {
        SerialPeer computer = SerialPeer.at(level, cable(0));
        modem.dataTerminalReady(computer != null && (computer.linesFrom(cable(0).port()) & SerialEvent.DSR) != 0);
        ExchangeBlockEntity exchange = line.exchange();
        Tone tone = exchange == null ? Tone.OFF : exchange.tone(line());
        Modem peer = exchange == null ? null : exchange.peerModem(line());
        boolean ringing = exchange != null && exchange.isRinging(line());
        modem.tick(ringing, tone, peer);
        if (!offHook && modem.isOffHook()) {
            incoming = ringing;
        }
        char key = modem.takeDialled();
        if (key != 0 && exchange != null) {
            exchange.digit(line(), key);
        }
        if (key != 0) {
            tell(new ModemSoundPayload(worldPosition, heard, key));
        }
        send(modem.takeOutput());
    }

    private void meter() {
        ExchangeBlockEntity exchange = line.exchange();
        if (!isOffHook() || incoming || exchange == null || !exchange.isConnected(line())) {
            meter.end();
        } else if (meter.talk(new CallEvent.Caller((ServerLevel) level, line.id(), null, CallEvent.Kind.MODEM)) != null) {
            modem.drop();
            meter.end();
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        meter.end();
    }

    private void speak() {
        if (offHook != isOffHook()) {
            offHook = !offHook;
            level.playSound(null, worldPosition, Registry.SOUND_MODEM_RELAY.get(), SoundSource.BLOCKS, 0.4F, 1);
        }
        ExchangeBlockEntity exchange = line.exchange();
        Tone now = on ? modem.speaker(exchange == null ? Tone.OFF : exchange.tone(line())) : Tone.OFF;
        if (now != heard || now != Tone.OFF && level.getGameTime() % REPEAT == 0) {
            heard = now;
            tell(new ModemSoundPayload(worldPosition, heard, ModemSoundPayload.NO_KEY));
        }
    }

    private void tell(ModemSoundPayload payload) {
        for (ServerPlayer player : ((ServerLevel) level).players()) {
            if (player.connection.hasChannel(ModemSoundPayload.TYPE)
                    && player.position().closerThan(worldPosition.getCenter(), HEARD + 4)) {
                PacketDistributor.sendToPlayer(player, payload);
            }
        }
    }

    Component describe() {
        String state = switchedOff ? "modem_switched_off" : !on ? "phone_modem_off" : line.exchangePos() == null ? "phone_modem_no_line"
                : cable(0) == null ? "phone_modem_no_computer" : modem.hasCarrier() ? "phone_modem_connected"
                : modem.isOffHook() ? "phone_modem_calling" : modem.answersCalls() ? "phone_modem_answers" : "phone_modem_ready";
        return Component.translatable("message.tactcraft." + state, modem.speed());
    }

    /** Takes off one cable. Returns its item, or null when there is none. */
    DeferredItem<Item> pullCable() {
        return !Lines.disconnect(this, 0, false).isEmpty() ? Registry.PHONE_CABLE : pullSerial() ? Registry.SERIAL_CABLE : null;
    }

    /** The client draws the line too. */
    @Override
    protected void saveCables(CompoundTag tag) {
        super.saveCables(tag);
        line.save(tag);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putIntArray("settings", modem.save());
        tag.putBoolean("started", started);
        tag.putBoolean("switched_off", switchedOff);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        line.load(tag);
        modem.load(tag.getIntArray("settings"));
        started = tag.getBoolean("started");
        switchedOff = tag.getBoolean("switched_off");
    }
}
