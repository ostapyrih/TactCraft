package tactcraft.mod.power;

import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.telephone.ExchangeBatteryItem;

/**
 * 48 V for the telephone equipment beside it when the mains fail. It holds batteries of our own, and VoltCraft can bring
 * 48 V from its battery blocks to the terminals; those are used first.
 */
public final class BatteryCabinetBlockEntity extends BlockEntity implements MainsPower.Appliance {
    static final int SLOTS = 4;
    private static final double CHARGING_EFFICIENCY = 0.85, HOURS_PER_TICK = 1 / 72_000.0;

    private final MainsPower terminals;
    /** Wh, or -1 for an empty place. */
    private final double[] charges = new double[SLOTS];
    /** What the terminals give, and what is asked of them during this tick, W. */
    private double taken, asked;
    /** One of the devices charges the batteries, the one that can spare the most. */
    private BlockPos charger;
    private double chargerWatts;
    private long chargedAt;

    public BatteryCabinetBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.BATTERY_CABINET_ENTITY.get(), pos, state);
        Arrays.fill(charges, -1);
        terminals = MainsPower.battery(this, () -> taken);
    }

    @Override
    public MainsPower mains() { return terminals; }

    public int batteries() { return (int) Arrays.stream(charges).filter(c -> c >= 0).count(); }

    private double stored() { return Arrays.stream(charges).filter(c -> c >= 0).sum(); }

    /** Of our own batteries. With 48 V at the terminals nobody can know, so it is taken for full. */
    int percent() { return terminals.isPresent() ? 100 : batteries() == 0 ? 0 : (int) Math.ceil(100 * stored() / (batteries() * ExchangeBatteryItem.CAPACITY)); }

    void serverTick() {
        if (asked != taken) {
            taken = asked;
        }
        asked = 0;
        int lamps = terminals.isPresent() ? SLOTS : (int) Math.ceil(stored() / ExchangeBatteryItem.CAPACITY - 1e-6);
        if (getBlockState().getValue(BatteryCabinetBlock.CHARGE) != lamps) {
            level.setBlock(worldPosition, getBlockState().setValue(BatteryCabinetBlock.CHARGE, lamps), Block.UPDATE_CLIENTS);
        }
    }

    /** Gives a device power for a tick. Returns false when there is none. */
    boolean supply(double watts) {
        if (terminals.isPresent()) {
            asked += watts;
            return true;
        }
        double stored = stored(), left = stored - watts * HOURS_PER_TICK;
        if (stored <= 0) {
            return false;
        }
        scale(Math.max(0, left) / stored);
        return true;
    }

    private void scale(double factor) {
        for (int i = 0; i < SLOTS; i++) {
            charges[i] = charges[i] < 0 ? -1 : charges[i] * factor;
        }
        setChanged();
    }

    private boolean isFull() { return stored() >= batteries() * ExchangeBatteryItem.CAPACITY - 1e-6; }

    private boolean charges(BlockPos device, double watts) {
        return charger == null || charger.equals(device) || watts > chargerWatts || level.getGameTime() > chargedAt + 2;
    }

    double chargingWatts(BlockPos device, double watts) { return isFull() || !charges(device, watts) ? 0 : watts; }

    /** A device beside it has mains and charges the batteries for a tick, unless another one does. */
    void charge(BlockPos device, double watts) {
        if (isFull() || !charges(device, watts)) {
            return;
        }
        charger = device;
        chargerWatts = watts;
        chargedAt = level.getGameTime();
        double each = watts * CHARGING_EFFICIENCY * HOURS_PER_TICK
                / Arrays.stream(charges).filter(c -> c >= 0 && c < ExchangeBatteryItem.CAPACITY).count();
        for (int i = 0; i < SLOTS; i++) {
            if (charges[i] >= 0) {
                charges[i] = Math.min(ExchangeBatteryItem.CAPACITY, charges[i] + each);
            }
        }
        setChanged();
    }

    // ---- Batteries ----

    void insert(Player player, ItemStack stack) {
        for (int i = 0; i < SLOTS; i++) {
            if (charges[i] < 0) {
                charges[i] = ExchangeBatteryItem.charge(stack);
                stack.consume(1, player);
                setChanged();
                Cables.click(level, worldPosition, 1.2F);
                return;
            }
        }
        Cables.say(player, "cabinet_full");
    }

    private ItemStack take(int slot) {
        ItemStack stack = ExchangeBatteryItem.withCharge(charges[slot]);
        charges[slot] = -1;
        setChanged();
        return stack;
    }

    void unscrew(Player player) {
        for (int i = SLOTS - 1; i >= 0; i--) {
            if (charges[i] >= 0) {
                player.getInventory().placeItemBackInInventory(take(i));
                Cables.click(level, worldPosition, 0.8F);
                return;
            }
        }
    }

    void dismantle() {
        for (int i = 0; i < SLOTS; i++) {
            if (charges[i] >= 0) {
                Block.popResource(level, worldPosition, take(i));
            }
        }
    }

    Component describe() {
        return Component.translatable("message.tactcraft." + (terminals.isPresent() ? "cabinet_wired" : batteries() == 0 ? "cabinet_empty" : "cabinet_status"),
                batteries(), SLOTS, percent(), Math.round(taken));
    }

    // ---- Life of the block ----

    @Override
    public void onLoad() {
        super.onLoad();
        terminals.attach();
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        terminals.detach();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ListTag list = new ListTag();
        Arrays.stream(charges).forEach(charge -> list.add(DoubleTag.valueOf(charge)));
        tag.put("charges", list);
        terminals.save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        ListTag list = tag.getList("charges", Tag.TAG_DOUBLE);
        for (int i = 0; i < SLOTS; i++) {
            charges[i] = i < list.size() ? Math.min(list.getDouble(i), ExchangeBatteryItem.CAPACITY) : -1;
        }
        terminals.load(tag);
    }
}
