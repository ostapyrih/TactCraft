package tactcraft.mod.walkie;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredItem;
import tactcraft.emulator.SerialEvent;
import tactcraft.mod.Registry;
import tactcraft.mod.block.SerialDeviceBlockEntity;
import tactcraft.mod.block.SerialPeer;
import tactcraft.mod.mobile.DataPort;
import tactcraft.mod.mobile.MobileItem;
import tactcraft.mod.mobile.Mobiles;
import tactcraft.mod.mobile.PhoneHolder;
import tactcraft.mod.power.MainsPower;
import tactcraft.mod.telephone.Lines;

/**
 * A cradle that fills the battery of a walkie-talkie or a telephone in a quarter of an hour. A telephone that is on stays
 * in its network there, and a computer at the data cable can use it.
 */
public final class ChargerBlockEntity extends SerialDeviceBlockEntity implements PhoneHolder {
    private static final double IDLE_WATTS = 1, EFFICIENCY = 0.8;
    /** Into the battery. More than that the adapter for 24 V cannot give. */
    private static final double MOST = 32;
    private static final int INTERVAL = 20;

    private final DataPort data = new DataPort();
    private ItemStack content = ItemStack.EMPTY;

    public ChargerBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.CHARGER_ENTITY.get(), pos, state, new MainsPower.Inlet(5.5, 1.2, 12.6, MainsPower.Plug.DC_24));
    }

    @Override
    protected double demand() { return IDLE_WATTS + wanted() / EFFICIENCY; }

    @Override
    public DeferredItem<Item> cableItem() { return Registry.PHONE_DATA_CABLE; }

    @Override
    public Vec3 serialSocket() { return new Vec3(10.5, 1.2, 12.6); }

    /** The telephone answers, also without mains. */
    @Override
    protected boolean isWorking() { return data.isAlive(); }

    @Override
    protected void receive(byte[] characters) { data.modem().receive(characters); }

    @Override
    public int linesFrom(int port) {
        return !data.isAlive() ? 0 : SerialEvent.DSR | (data.modem().isReady() ? SerialEvent.CTS : 0) | (data.modem().hasCarrier() ? SerialEvent.DCD : 0)
                | (data.modem().isRinging() ? SerialEvent.RI : 0);
    }

    @Override
    public ServerLevel phoneLevel() { return (ServerLevel) level; }

    @Override
    public Vec3 phonePosition() { return Vec3.atLowerCornerOf(worldPosition).add(0.5, 0.6, 0.5); }

    @Override
    public ServerPlayer phoneUser() { return null; }

    @Override
    public DataPort dataPort() { return data; }

    /** Takes the data cable off. Returns false when there is none. */
    boolean unplug() { return pullSerial(); }

    public ItemStack content() { return content; }

    private double wanted() { return content.getItem() instanceof Rechargeable item ? Math.min(MOST, item.wantedWatts(content)) : 0; }

    /** Puts something else in and returns what was there. */
    public ItemStack swap(ItemStack next) {
        ItemStack old = content;
        content = next;
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        return old;
    }

    void serverTick() {
        if (level.getGameTime() % INTERVAL == 0 && wanted() > 0 && mains().isPresent()) {
            ((Rechargeable) content.getItem()).fill(content, wanted(), INTERVAL);
            setChanged();
        }
        if (isCheckTime(this)) {
            checkSerial();
        }
        if (content.getItem() instanceof MobileItem) {
            Mobiles.dock(this, content);
        }
        SerialPeer computer = SerialPeer.at(level, cable(0));
        data.modem().dataTerminalReady(computer != null && (computer.linesFrom(cable(0).port()) & SerialEvent.DSR) != 0);
        send(data.modem().takeOutput());
        if (data.modem().isOffHook()) {
            Lines.wake(level, worldPosition);
            if (cable(0) != null) {
                Lines.wake(level, cable(0).pos());
            }
        }
    }

    void tell(Player player) {
        player.displayClientMessage(content.isEmpty() ? Component.translatable("message.tactcraft.charger_empty")
                : Component.translatable(mains().isPresent() ? "message.tactcraft.charger_charging" : "message.tactcraft.charger_off",
                        Rechargeable.percent(content)), true);
    }

    private void saveContent(CompoundTag tag, HolderLookup.Provider registries) {
        if (!content.isEmpty()) {
            tag.put("content", content.save(registries));
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        saveContent(tag, registries);
        tag.putIntArray("modem", data.modem().save());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        content = tag.contains("content") ? ItemStack.parseOptional(registries, tag.getCompound("content")) : ItemStack.EMPTY;
        data.modem().load(tag.getIntArray("modem"));
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        saveContent(tag, registries);
        return tag;
    }
}
