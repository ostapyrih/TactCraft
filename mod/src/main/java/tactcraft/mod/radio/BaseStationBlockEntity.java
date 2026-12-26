package tactcraft.mod.radio;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.network.RadioPayload;
import tactcraft.mod.network.StationPayload;
import tactcraft.mod.power.MainsPower;
import tactcraft.mod.radio.Airwaves.Heard;
import tactcraft.mod.radio.BaseStationBlock.Lamps;
import tactcraft.mod.walkie.Band;
import tactcraft.mod.walkie.Walkies;

/** A radio with 25 W, or the legal 4 W on CB. Everybody near it hears it. */
public final class BaseStationBlockEntity extends PanelRadioBlockEntity {
    private static final double WATTS = 25, STANDBY = 12, TRANSMITTER_LOSS = 2.2;
    /** How far its speaker carries, blocks. The state goes a little further, so that nothing is late. */
    public static final int LOUD = 16;
    private static final int KNOWN = 24;
    /** A held key repeats every four ticks. */
    private static final int KEY_TICKS = 8;

    private Airwaves.VoiceSet radio;
    private UUID talker;
    private long talksUntil;
    private RadioPayload state = RadioPayload.off(Band.VHF);
    private final Map<UUID, RadioPayload> sent = new HashMap<>();

    public BaseStationBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.BASE_STATION_ENTITY.get(), pos, state, new MainsPower.Inlet(3, 2.5, 14), new Vec3(6.5, 2.5, 14));
    }

    @Override
    protected double demand() { return radio == null ? 1 : state.talking() ? STANDBY + watts() * TRANSMITTER_LOSS : STANDBY; }

    private double watts() { return band() == Band.CB ? band().watts() : WATTS; }

    @Override
    public boolean isJammer() { return false; }

    /** What it does now. */
    public RadioPayload state() { return state; }

    void talk(Player player) {
        if (radio == null) {
            Cables.say(player, settings().on() ? "radio_no_power" : "station_off");
        } else if (talker == null || talker.equals(player.getUUID())) {
            talker = player.getUUID();
            talksUntil = level.getGameTime() + KEY_TICKS;
        }
    }

    @Override
    void tuned() {
        if (radio != null) {
            radio.tune(band().mhz(settings().channel()), settings().talkMhz(band()));
        }
    }

    @Override
    protected void serverTick() {
        super.serverTick();
        if (!settings().on() || !mains().isPresent()) {
            close();
        } else if (radio == null && isReady()) {
            Mount mount = mount(0);
            double mhz = band().mhz(settings().channel());
            radio = Airwaves.of((ServerLevel) level).openVoice(point(mount), antenna(mount, mhz), band().mode(), mhz,
                    settings().talkMhz(band()), watts());
        }
        if (radio == null) {
            state = RadioPayload.off(band());
        } else {
            work();
        }
        publish();
        Lamps lamps = radio == null ? Lamps.OFF : state.talking() ? Lamps.TX : Lamps.RX;
        if (getBlockState().getValue(BaseStationBlock.LAMPS) != lamps) {
            level.setBlock(worldPosition, getBlockState().setValue(BaseStationBlock.LAMPS, lamps), Block.UPDATE_CLIENTS);
        }
    }

    private void work() {
        if (level.getGameTime() > talksUntil) {
            talker = null;
        }
        boolean talking = talker != null;
        radio.say(talker, 1);
        radio.key(talking);
        Heard heard = radio.heard();
        boolean open = !talking && settings().opensAt(heard.aboveNoise());
        state = new RadioPayload(band(), true, talking, open, open && heard.tones(), open ? (int) Math.round(heard.quality() * 20) * 5 : 0,
                talking ? 0 : Walkies.meter(heard), settings().volume());
        if (open && heard.speaker() != null && heard.quality() > 0.02) {
            for (Player player : level.players()) {
                if (!player.getUUID().equals(heard.speaker()) && isNear(player, LOUD)) {
                    Walkies.play(heard.speaker(), new Walkies.Listener(player.getUUID(), band(), worldPosition));
                }
            }
        }
    }

    private boolean isNear(Player player, int distance) { return player.position().closerThan(Vec3.atCenterOf(worldPosition), distance); }

    private void publish() {
        sent.keySet().removeIf(id -> level.getPlayerByUUID(id) == null);
        for (Player player : level.players()) {
            RadioPayload now = isNear(player, KNOWN) ? state : RadioPayload.off(band()), before = sent.get(player.getUUID());
            if (!now.equals(before) && (now.on() || before != null) && player instanceof ServerPlayer receiver) {
                if (now.on()) {
                    sent.put(player.getUUID(), now);
                } else {
                    sent.remove(player.getUUID());
                }
                send(receiver, now);
            }
        }
    }

    private void send(ServerPlayer player, RadioPayload state) {
        if (player.connection.hasChannel(StationPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, new StationPayload(worldPosition, state));
        }
    }

    @Override
    protected void close() {
        if (radio != null) {
            radio.close();
            radio = null;
        }
        talker = null;
    }

    @Override
    public void setRemoved() {
        if (!level.isClientSide) {
            state = RadioPayload.off(band());
            for (UUID id : sent.keySet()) {
                if (level.getPlayerByUUID(id) instanceof ServerPlayer player) {
                    send(player, state);
                }
            }
            sent.clear();
        }
        super.setRemoved();
    }

    @Override
    protected boolean isWorking() { return radio != null; }
}
