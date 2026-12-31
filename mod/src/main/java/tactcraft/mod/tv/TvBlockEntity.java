package tactcraft.mod.tv;

import java.util.EnumMap;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.console.ConsoleBlockEntity;
import tactcraft.mod.power.MainsPower;
import tactcraft.mod.sound.AudioCables;
import tactcraft.mod.sound.SoundOutput;

/** A television: its switch, its channel, and where its cables go. The picture itself is made by the clients. */
public final class TvBlockEntity extends BlockEntity implements MainsPower.Appliance, SoundOutput {
    public static final int LOUDEST = 10;
    private static final int CHECK_INTERVAL = 4;
    /** After a chunk loads, its power network needs a moment. A set that was on waits this long for it. */
    private static final int WAKE_PATIENCE = 100;

    private final MainsPower mains;
    private final Map<TvInput, BlockPos> sources = new EnumMap<>(TvInput.class);
    /** At the white and the red socket. */
    private BlockPos sound;
    private boolean on;
    private int channel = 1, volume = 5;
    private TvInput input = TvInput.ANTENNA;
    private int ticksSinceLoad;
    /** On the client: when it last showed something new, and whether that was the volume. */
    private long changedAt;
    private boolean volumeChanged;

    public TvBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.TV_ENTITY.get(), pos, state);
        mains = MainsPower.of(this, this::demand, model() == TvBlock.Model.WOODEN ? new MainsPower.Inlet(4, 5, 14.9) : new MainsPower.Inlet(3, 3, 14.9));
    }

    public TvBlock.Model model() { return ((TvBlock) getBlockState().getBlock()).model(); }

    @Override
    public MainsPower mains() { return mains; }

    private double demand() { return on ? model().watts : model().standbyWatts; }

    public boolean isLit() { return getBlockState().getValue(TvBlock.LIT); }

    public int channel() { return channel; }

    public int volume() { return volume; }

    public TvInput input() { return input; }

    public boolean volumeChanged() { return volumeChanged; }

    /** Client only. */
    public long millisSinceChange() { return Util.getMillis() - changedAt; }

    /** Where the cable at this socket goes, or null. */
    public BlockPos source(TvInput socket) { return sources.get(socket); }

    /** The computer or console that it is set to, or null. */
    public BlockPos shownSource() { return input == TvInput.ANTENNA && channel != ConsoleBlockEntity.CHANNEL ? null : sources.get(input); }

    /** Whether the white and the red socket have the sound of a console. */
    public boolean hasConsoleSound() { return sourceEntity(TvInput.RCA) instanceof AvSource source && source.hasSound(); }

    private AvSource sourceEntity(TvInput socket) {
        BlockPos pos = sources.get(socket);
        return pos != null && level.isLoaded(pos) && level.getBlockEntity(pos) instanceof AvSource source ? source : null;
    }

    /** What a player should know who looks at it and sees no picture. */
    Component advice() {
        if (isLit() && shownSource() != null && level.getBlockEntity(shownSource()) instanceof ConsoleBlockEntity console && console.problem() != null) {
            return console.problem();
        }
        String key = !on ? "tv_off" : !isLit() ? "tv_unplugged"
                : input == TvInput.ANTENNA && sources.get(input) != null ? "console_tv_channel" : input == TvInput.ANTENNA ? model() == TvBlock.Model.WOODEN ? "tv_snow" : "tv_snow_input" : "tv_no_cable";
        return Component.translatable("message.tactcraft." + key);
    }

    /** A button at the front or of the remote control. Returns whether it did something. */
    public boolean press(TvKey key, Player player) {
        if (key == TvKey.POWER) {
            on = !on;
            mains.reset();
            level.playSound(null, worldPosition, Registry.SOUND_POWER_SWITCH.get(), SoundSource.BLOCKS, 0.4F, 1.1F);
        } else {
            boolean wooden = model() == TvBlock.Model.WOODEN;
            if (!isLit() && !wooden) {
                return false;  // electronic buttons; those of the old set are switches
            }
            switch (key) {
                case VOLUME_DOWN -> volume = Math.max(0, volume - 1);
                case VOLUME_UP -> volume = Math.min(LOUDEST, volume + 1);
                case VOLUME_KNOB -> volume = (volume + 1) % (LOUDEST + 1);
                case INPUT -> input = TvInput.values()[(input.ordinal() + 1) % TvInput.values().length];
                default -> {
                    int to = key.channel() > 0 ? key.channel() : key == TvKey.CHANNEL_UP ? channel % model().channels + 1
                            : (channel + model().channels - 2) % model().channels + 1;
                    if (to > model().channels) {
                        return false;
                    }
                    if (input == TvInput.ANTENNA || key.channel() > 0) {
                        channel = to;
                    }
                    input = TvInput.ANTENNA;
                }
            }
            Cables.click(level, worldPosition, 1.3F);
            if (wooden) {
                player.displayClientMessage(key == TvKey.VOLUME_KNOB ? Component.translatable("message.tactcraft.tv_volume", volume)
                        : Component.translatable("message.tactcraft.tv_channel", channel), true);
            }
        }
        update();
        tellClients();
        return true;
    }

    /** @param pos a source whose socket is free, or null to disconnect */
    void connect(TvInput socket, BlockPos pos) {
        if (pos == null) {
            sources.remove(socket);
        } else {
            sources.put(socket, pos.immutable());
            sourceEntity(socket).attachTelevision(socket, worldPosition);
        }
        tellClients();
    }

    @Override
    public BlockPos soundSource() { return sound; }

    @Override
    public void connectSound(BlockPos computer) {
        sound = computer == null ? null : computer.immutable();
        AudioCables.check(level, this);
        tellClients();
    }

    @Override
    public float loudness() { return input == TvInput.RCA ? ownLoudness() : 0; }

    /** Of whatever it is set to. */
    public float ownLoudness() { return isLit() ? (float) volume / LOUDEST : 0; }

    void dropCables() {
        AudioCables.drop(level, this);
        sources.keySet().forEach(socket -> Cables.drop(level, worldPosition, AvCables.item(socket)));
        sources.clear();
    }

    void serverTick() {
        if (mains.isPresent()) {
            ticksSinceLoad = WAKE_PATIENCE;  // its network is awake, so from now on no power means no power
        } else if (ticksSinceLoad < WAKE_PATIENCE) {
            ticksSinceLoad++;
        }
        if (level.getGameTime() % CHECK_INTERVAL != 0) {
            return;
        }
        for (TvInput socket : TvInput.values()) {
            if (sources.get(socket) != null && level.isLoaded(sources.get(socket))) {
                AvSource source = sourceEntity(socket);
                if (source == null || !source.hasSocket(socket) || !source.attachTelevision(socket, worldPosition)) {
                    connect(socket, null);  // the computer or its card is gone
                    Cables.drop(level, worldPosition, AvCables.item(socket));
                }
            }
        }
        AudioCables.check(level, this);
        update();
    }

    private void update() {
        boolean lit = on && (mains.isPresent() || isLit() && ticksSinceLoad < WAKE_PATIENCE);
        if (lit != isLit()) {
            if (lit) {
                level.playSound(null, worldPosition, Registry.SOUND_MONITOR_ON.get(), SoundSource.BLOCKS, 0.4F, 0.9F);
            }
            level.setBlock(worldPosition, getBlockState().setValue(TvBlock.LIT, lit), Block.UPDATE_CLIENTS);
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
        tag.putBoolean("on", on);
        tag.putInt("channel", channel);
        tag.putInt("volume", volume);
        tag.putString("input", input.name());
        CompoundTag cables = new CompoundTag();
        sources.forEach((socket, pos) -> cables.put(socket.name(), NbtUtils.writeBlockPos(pos)));
        tag.put("cables", cables);
        if (sound != null) {
            tag.put("sound", NbtUtils.writeBlockPos(sound));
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
        boolean wasOn = on;
        int oldChannel = channel, oldVolume = volume;
        TvInput oldInput = input;
        on = tag.getBoolean("on");
        channel = tag.contains("channel") ? Math.clamp(tag.getInt("channel"), 1, model().channels) : 1;
        volume = tag.contains("volume") ? Math.clamp(tag.getInt("volume"), 0, LOUDEST) : 5;
        input = TvInput.ANTENNA;
        sources.clear();
        for (TvInput socket : TvInput.values()) {
            if (model().has(socket)) {
                if (socket.name().equals(tag.getString("input"))) {
                    input = socket;
                }
                NbtUtils.readBlockPos(tag.getCompound("cables"), socket.name()).ifPresent(pos -> sources.put(socket, pos));
            }
        }
        sound = NbtUtils.readBlockPos(tag, "sound").orElse(null);
        if (wasOn != on || oldChannel != channel || oldVolume != volume || oldInput != input) {
            changedAt = Util.getMillis();
            volumeChanged = oldVolume != volume;
        }
        mains.load(tag);
    }
}
