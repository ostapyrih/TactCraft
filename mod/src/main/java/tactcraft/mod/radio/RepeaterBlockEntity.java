package tactcraft.mod.radio;

import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.power.Backup;
import tactcraft.mod.power.MainsPower;
import tactcraft.mod.radio.Repeaters.Repeater;
import tactcraft.mod.radio.Repeaters.Settings;
import tactcraft.mod.walkie.Band;

/** The box of a {@link Repeater}: its cables, its mains and the commands from a computer. */
public final class RepeaterBlockEntity extends RadioDeviceBlockEntity {
    private static final String HELP = """
            FREQ mhz   output, such as 145.6 or 438.65
            SQL 1-9    how strong a signal has to be
            TOT sec    longest transmission, 10-600
            ON, OFF    switch it
            STATUS     how it is set and what it hears""".replace("\n", "\r\n");

    private final Backup backup = new Backup(this);
    private final DeviceConsole console = new DeviceConsole(this::command);

    public RepeaterBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.REPEATER_ENTITY.get(), pos, state, new MainsPower.Inlet(4.6, 2, 14), new Vec3(8, 5, 14),
                new Vec3(7.5, 2, 14), new Vec3(10, 2, 14));
    }

    public Repeater repeater() { return Repeaters.of((ServerLevel) level).at(worldPosition); }

    @Override
    protected double demand() { return load() + backup.chargingWatts(); }

    private double load() {
        if (!(level instanceof ServerLevel)) {
            return 0;
        }
        Repeater repeater = repeater();
        return repeater.isSending() ? 20 + Repeater.WATTS * 2.2 : repeater.isWorking() ? 20 : 2;
    }

    @Override
    public String connectedMessage(int socket) { return socket == 0 ? "connected_input" : "connected_output"; }

    /** The repeater goes on by itself, also when this chunk is gone. */
    @Override
    protected void close() { }

    private Optional<Mount> look(int socket, Optional<Mount> before) {
        BlockPos antenna = antennaPos(socket);
        return antenna == null ? Optional.empty() : level.isLoaded(antenna) ? Optional.ofNullable(mount(socket)) : before;
    }

    private void set(Settings settings) {
        Repeater repeater = repeater();
        boolean power = backup.isPowered() || !isSettled() && repeater.isPowered();
        if (repeater.set(settings, look(0, repeater.input()), look(1, repeater.output()), power)) {
            Repeaters.of((ServerLevel) level).setDirty();
        }
    }

    @Override
    protected void serverTick() {
        super.serverTick();
        backup.tick(mains().isPresent(), load());
        set(repeater().settings());
        boolean on = repeater().isWorking();
        if (getBlockState().getValue(SwitchedRadioBlock.ON) != on) {
            level.setBlock(worldPosition, getBlockState().setValue(SwitchedRadioBlock.ON, on), Block.UPDATE_CLIENTS);
        }
    }

    void click(Player player, boolean toggle) {
        Settings s = repeater().settings();
        if (toggle) {
            s = new Settings(!s.on(), s.band(), s.channel(), s.squelch(), s.timeout());
            set(s);
            Cables.click(level, worldPosition, s.on() ? 1.1F : 0.8F);
        }
        String key = !s.on() ? "repeater_off" : !backup.isPowered() ? "radio_no_power" : freeSocket() >= 0 ? "repeater_antennas" : "repeater_status";
        player.displayClientMessage(Component.translatable("message.tactcraft." + key, mhz(s.band().mhz(s.channel())),
                mhz(s.band().inputMhz(s.channel()))), true);
    }

    private static String mhz(double value) { return String.format(Locale.ROOT, "%.3f", value); }

    @Override
    protected boolean isWorking() { return backup.isPowered(); }

    @Override
    protected void receive(byte[] characters) { send(console.receive(characters)); }

    private String command(String[] words) {
        Settings s = repeater().settings();
        double value = DeviceConsole.number(words, 1);
        switch (words[0]) {
            case "HELP", "?" -> { return HELP; }
            case "STATUS" -> { }
            case "ON", "OFF" -> set(new Settings(words[0].equals("ON"), s.band(), s.channel(), s.squelch(), s.timeout()));
            case "FREQ" -> {
                Band band = value > 300 ? Band.UHF : Band.VHF;
                int channel = band.channelAt(value);
                if (!band.canRepeat(channel)) {
                    return "? 144.600 to 146.000 or 437.600 to 440.000 in steps of 0.025";
                }
                set(new Settings(s.on(), band, channel, s.squelch(), s.timeout()));
            }
            case "SQL" -> {
                if (!(value >= 1 && value <= 9)) {
                    return "? 1 to 9";
                }
                set(new Settings(s.on(), s.band(), s.channel(), (int) value, s.timeout()));
            }
            case "TOT" -> {
                if (!(value >= 10 && value <= 600)) {
                    return "? 10 to 600 seconds";
                }
                set(new Settings(s.on(), s.band(), s.channel(), s.squelch(), (int) value));
            }
            default -> { return null; }
        }
        Repeater repeater = repeater();
        s = repeater.settings();
        String state = !s.on() ? "OFF" : freeSocket() >= 0 ? "ANTENNA MISSING" : repeater.isSending() ? "SENDING" : "READY";
        return "OUT " + mhz(s.band().mhz(s.channel())) + "  IN " + mhz(s.band().inputMhz(s.channel())) + "  SQL " + s.squelch()
                + "  TOT " + s.timeout() + "\r\n" + state + "  SIGNAL " + Math.round(repeater.signal()) + " DB";
    }
}
