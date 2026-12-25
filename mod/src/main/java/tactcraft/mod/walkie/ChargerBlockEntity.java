package tactcraft.mod.walkie;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import tactcraft.mod.Registry;
import tactcraft.mod.power.MainsPower;

/** A cradle that fills the battery of a walkie-talkie or a telephone in a quarter of an hour. */
public final class ChargerBlockEntity extends BlockEntity implements MainsPower.Appliance {
    private static final double IDLE_WATTS = 1, CHARGING_WATTS = 35, INTO_BATTERY = 28;
    private static final int INTERVAL = 20;

    private final MainsPower mains;
    private ItemStack content = ItemStack.EMPTY;

    public ChargerBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.CHARGER_ENTITY.get(), pos, state);
        mains = MainsPower.of(this, () -> isCharging() ? CHARGING_WATTS : IDLE_WATTS, new MainsPower.Inlet(5.5, 1.2, 12.6, MainsPower.Plug.FLAT));
    }

    @Override
    public MainsPower mains() { return mains; }

    public ItemStack content() { return content; }

    private boolean isCharging() { return content.getItem() instanceof Rechargeable item && Rechargeable.charge(content) < item.capacity(); }

    /** Puts something else in and returns what was there. */
    public ItemStack swap(ItemStack next) {
        ItemStack old = content;
        content = next;
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        return old;
    }

    void serverTick() {
        if (level.getGameTime() % INTERVAL == 0 && isCharging() && mains.isPresent()) {
            Rechargeable.setCharge(content, Rechargeable.charge(content) + INTO_BATTERY * INTERVAL / 72_000);
            setChanged();
        }
    }

    void tell(Player player) {
        player.displayClientMessage(content.isEmpty() ? Component.translatable("message.tactcraft.charger_empty")
                : Component.translatable(mains.isPresent() ? "message.tactcraft.charger_charging" : "message.tactcraft.charger_off",
                        Rechargeable.percent(content)), true);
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

    private void saveContent(CompoundTag tag, HolderLookup.Provider registries) {
        if (!content.isEmpty()) {
            tag.put("content", content.save(registries));
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        saveContent(tag, registries);
        mains.save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        content = tag.contains("content") ? ItemStack.parseOptional(registries, tag.getCompound("content")) : ItemStack.EMPTY;
        mains.load(tag);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveContent(tag, registries);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
