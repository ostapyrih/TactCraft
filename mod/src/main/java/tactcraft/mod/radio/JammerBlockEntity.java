package tactcraft.mod.radio;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.power.MainsPower;
import tactcraft.mod.walkie.WalkieItem;
import tactcraft.mod.walkie.WalkieSettings;
import tactcraft.radio.Mode;

/**
 * Sends noise on one channel, or over a megahertz, where each channel gets only a little of it.
 * The volume of its settings is the power, and squelch above 0 means wide.
 */
public final class JammerBlockEntity extends PanelRadioBlockEntity {
    private static final double WATTS_PER_STEP = 2, TRANSMITTER_LOSS = 2.2;

    private Airwaves.VoiceSet radio;

    public JammerBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.JAMMER_ENTITY.get(), pos, state, new MainsPower.Inlet(3.6, 2, 13.5), new Vec3(7, 2, 13.5));
    }

    private double watts() { return WATTS_PER_STEP * Math.max(1, settings().volume()); }

    @Override
    protected double demand() { return radio == null ? 1 : 10 + watts() * TRANSMITTER_LOSS; }

    @Override
    public boolean isJammer() { return true; }

    @Override
    void tuned() { close(); }

    void toggle(Player player) {
        WalkieSettings s = settings();
        tune(band(), new WalkieSettings(!s.on(), s.channel(), s.volume(), s.squelch()));
        Cables.click(level, worldPosition, s.on() ? 0.8F : 1.1F);
        player.displayClientMessage(Component.translatable(s.on() ? "message.tactcraft.jammer_off" : mains().isPresent()
                ? "message.tactcraft.jammer_on" : "message.tactcraft.radio_no_power", WalkieItem.frequency(band(), settings())), true);
    }

    @Override
    protected void serverTick() {
        super.serverTick();
        if (!settings().on() || !mains().isPresent()) {
            close();
        } else if (radio == null && isReady()) {
            Mount mount = mount(0);
            double mhz = band().mhz(settings().channel());
            radio = Airwaves.of((ServerLevel) level).openJammer(point(mount), antenna(mount, mhz),
                    settings().squelch() > 0 ? Mode.NOISE : band().mode(), mhz, watts());
        }
        if (getBlockState().getValue(SwitchedRadioBlock.ON) != (radio != null)) {
            level.setBlock(worldPosition, getBlockState().setValue(SwitchedRadioBlock.ON, radio != null), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void close() {
        if (radio != null) {
            radio.close();
            radio = null;
        }
    }

    @Override
    protected boolean isWorking() { return radio != null; }
}
