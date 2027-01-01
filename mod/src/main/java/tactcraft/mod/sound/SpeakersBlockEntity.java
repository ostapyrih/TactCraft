package tactcraft.mod.sound;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.power.MainsPower;

/** A pair of speakers with an amplifier in the right one. Its volume knob is its switch, too. */
public final class SpeakersBlockEntity extends BlockEntity implements MainsPower.Appliance, SoundOutput {
    public static final int LOUDEST = 5;
    private static final double WATTS = 8;
    private static final int CHECK_INTERVAL = 4;

    private final MainsPower mains = MainsPower.of(this, () -> volume() > 0 ? WATTS : 0, new MainsPower.Inlet(4.6, 2, 12.3, MainsPower.Plug.DC_12));
    private int volume;
    private BlockPos source;

    public SpeakersBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.SPEAKERS_ENTITY.get(), pos, state);
    }

    @Override
    public MainsPower mains() { return mains; }

    /** 0 is off. */
    public int volume() { return volume; }

    public boolean isLit() { return getBlockState().getValue(SpeakersBlock.LIT); }

    @Override
    public BlockPos soundSource() { return source; }

    @Override
    public float loudness() { return isLit() ? (float) volume / LOUDEST : 0; }

    Component describe() {
        return volume == 0 ? Component.translatable("message.tactcraft.speakers_off")
                : !mains.isPresent() ? Component.translatable("message.tactcraft.speakers_unplugged")
                : source == null ? Component.translatable("message.tactcraft.speakers_no_cable")
                : Component.translatable("message.tactcraft.speakers_volume", volume, LOUDEST);
    }

    /** One click further, and from the loudest to off. */
    void turnKnob() {
        volume = (volume + 1) % (LOUDEST + 1);
        if (volume == 1) {
            mains.reset();
        }
        Cables.click(level, worldPosition, 1.3F);
        update();
        tellClients();
    }

    @Override
    public void connectSound(BlockPos computer) {
        source = computer == null ? null : computer.immutable();
        AudioCables.check(level, this);
        tellClients();
    }

    void serverTick() {
        if (level.getGameTime() % CHECK_INTERVAL == 0) {
            AudioCables.check(level, this);
            update();
        }
    }

    private void update() {
        boolean lit = volume > 0 && mains.isPresent();
        if (lit != isLit()) {
            level.setBlock(worldPosition, getBlockState().setValue(SpeakersBlock.LIT, lit), Block.UPDATE_CLIENTS);
        }
    }

    private void tellClients() {
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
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
        CompoundTag tag = new CompoundTag();
        saveSettings(tag);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    private void saveSettings(CompoundTag tag) {
        tag.putInt("volume", volume);
        if (source != null) {
            tag.put("source", NbtUtils.writeBlockPos(source));
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        saveSettings(tag);
        mains.save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        volume = Math.clamp(tag.getInt("volume"), 0, LOUDEST);
        source = NbtUtils.readBlockPos(tag, "source").orElse(null);
        mains.load(tag);
    }
}
