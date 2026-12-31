package tactcraft.mod.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import tactcraft.emulator.ScreenFrame;
import tactcraft.emulator.VideoCard;
import tactcraft.mod.Registry;
import tactcraft.mod.power.MainsPower;

/** The electric side of a monitor: it has its own cord and its own switch. While that is on, it goes on and off with its computer. */
public final class MonitorBlockEntity extends PeripheralBlockEntity implements MainsPower.Appliance {
    /** After a chunk loads, its power network needs a moment. A monitor that was on waits this long for it. */
    private static final int WAKE_PATIENCE = 100;

    private final MainsPower mains;
    private boolean switchedOff;
    private boolean wanted;
    private boolean picture;
    private int ticksSinceLoad;

    public MonitorBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.MONITOR_ENTITY.get(), pos, state);
        mains = MainsPower.of(this, this::demand,
                new MainsPower.Inlet(4, 5 - (state.getValue(MonitorBlock.ON_CASE) ? MonitorBlock.DROP : 0), 14.9));
    }

    @Override
    public MainsPower mains() { return mains; }

    @Override
    public Port port() { return Port.VIDEO; }

    /** The plug has to fit; a picture appears only when the signal is right, too. */
    @Override
    boolean suits(PeripheralHost host) {
        if (!(host instanceof PcCaseBlockEntity computer)) {
            return block().signal() == VideoCard.VGA;
        }
        int card = computer.videoCard();
        return card >= 0 && (computer.card(card).signal() == VideoCard.VGA) == (block().signal() == VideoCard.VGA);
    }

    @Override
    public int cableLength() { return 4; }

    @Override
    void onCableLoose() { Cables.drop(level, worldPosition, block().cable()); }

    public MonitorBlock block() { return (MonitorBlock) getBlockState().getBlock(); }

    private double demand() { return wanted ? wattsWhenOn() : 0; }

    private double wattsWhenOn() { return block().watts(picture); }

    public boolean isLit() { return getBlockState().getValue(MonitorBlock.LIT); }

    /** What it takes from the UPS of its computer while the mains are gone, W. */
    double batteryWatts() { return isLit() && !mains.isPresent() ? wattsWhenOn() : 0; }

    /** Whether somebody has switched off just the monitor. */
    public boolean isSwitchedOff() { return switchedOff; }

    void toggle(Player player) {
        switchedOff = !switchedOff;
        mains.reset();
        level.playSound(null, worldPosition, Registry.SOUND_POWER_SWITCH.get(), SoundSource.BLOCKS, 0.4F, 1.3F);
        player.displayClientMessage(Component.translatable(switchedOff ? "message.tactcraft.monitor_off" : "message.tactcraft.monitor_on"), true);
        update();
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    void serverTick() {
        if (ticksSinceLoad < WAKE_PATIENCE) {
            ticksSinceLoad++;
        }
        if (level.getGameTime() % CHECK_INTERVAL != 0) {
            return;
        }
        checkCable();
        update();
    }

    private void update() {
        PcCaseBlockEntity computer = computer();
        wanted = !switchedOff && computer != null && computer.isOn();
        ScreenFrame frame = wanted ? computer.frame() : null;
        picture = frame != null && !frame.isBlank() && frame.card() == block().signal();
        boolean carriedOver = isLit() && wanted && (computer.isOnBattery() || ticksSinceLoad < WAKE_PATIENCE);
        boolean lit = wanted && (mains.isPresent() || carriedOver);
        if (lit != isLit()) {
            if (lit) {
                level.playSound(null, worldPosition, Registry.SOUND_MONITOR_ON.get(), SoundSource.BLOCKS, 0.3F, 1);
            }
            level.setBlock(worldPosition, getBlockState().setValue(MonitorBlock.LIT, lit), Block.UPDATE_CLIENTS);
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

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        tag.putBoolean("switched_off", switchedOff);
        return tag;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("switched_off", switchedOff);
        mains.save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        switchedOff = tag.getBoolean("switched_off");
        mains.load(tag);
    }
}
