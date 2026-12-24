package tactcraft.mod.telephone;

import java.util.Arrays;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import tactcraft.mod.Registry;
import tactcraft.mod.block.Cables;
import tactcraft.mod.block.SerialDeviceBlockEntity;
import tactcraft.mod.power.MainsPower;
import tactcraft.telephone.Exchange;
import tactcraft.telephone.Tone;

/** Connects an {@link Exchange} to its telephones, its computer, the mains and its battery. */
public final class ExchangeBlockEntity extends SerialDeviceBlockEntity {
    private static final double IDLE_WATTS = 40, WATTS_PER_LINE = 3, WATTS_PER_BELL = 8, CHARGING_WATTS = 40, CHARGING_EFFICIENCY = 0.85;
    private static final double HOURS_PER_TICK = 1 / 72_000.0;
    /** After a chunk loads, its power network needs a moment. */
    private static final int WAKE_PATIENCE = 100;

    private final Exchange exchange = new Exchange();
    private final BlockPos[] devices = new BlockPos[Exchange.LINES];
    /** Wh, or less than 0 without a battery. */
    private double battery = -1;
    private boolean on;
    private boolean onBattery;
    private int reported;
    private int ticksSinceLoad;

    public ExchangeBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.EXCHANGE_ENTITY.get(), pos, state, new MainsPower.Inlet(12, 3, 15));
    }

    private double load() {
        return IDLE_WATTS + WATTS_PER_LINE * exchange.busyLines() + WATTS_PER_BELL * exchange.ringingLines();
    }

    private boolean isCharging() { return battery >= 0 && battery < ExchangeBatteryItem.CAPACITY; }

    @Override
    protected double demand() { return load() + (isCharging() ? CHARGING_WATTS : 0); }

    @Override
    protected boolean isWorking() { return on; }

    public boolean isOn() { return on; }

    private int percent() { return (int) Math.ceil(100 * battery / ExchangeBatteryItem.CAPACITY); }

    // ---- Lines ----

    /** What is connected to a line, or null. */
    public BlockPos device(int line) { return devices[line]; }

    int freeLine() {
        for (int i = 0; i < devices.length; i++) {
            if (devices[i] == null) {
                return i;
            }
        }
        return -1;
    }

    void setDevice(int line, BlockPos pos) {
        devices[line] = pos;
        exchange.hook(line, false);
        changed();
    }

    /** The device of a line when its chunk is loaded, or null. */
    private LineBlockEntity find(int line) {
        BlockPos pos = devices[line];
        return pos != null && level.isLoaded(pos) && level.getBlockEntity(pos) instanceof LineBlockEntity device
                && worldPosition.equals(device.exchangePos()) && device.line() == line ? device : null;
    }

    void digit(int line, char key) {
        if (on) {
            exchange.digit(line, key);
        }
    }

    boolean isRinging(int line) { return on && exchange.isRinging(line); }

    Tone tone(int line) { return on ? exchange.tone(line) : Tone.OFF; }

    /** The device that a line talks to, or null. */
    LineBlockEntity peer(int line) {
        int peer = on ? exchange.peer(line) : -1;
        return peer < 0 ? null : find(peer);
    }

    // ---- Work ----

    @Override
    protected void receive(byte[] characters) { exchange.receive(characters); }

    void serverTick() {
        if (ticksSinceLoad < WAKE_PATIENCE) {
            ticksSinceLoad++;
        }
        if (isCheckTime(this)) {
            checkSerial();
            for (int line = 0; line < devices.length; line++) {
                if (devices[line] != null && level.isLoaded(devices[line]) && find(line) == null) {
                    setDevice(line, null);
                }
            }
        }
        takePower();
        if (on) {
            for (int line = 0; line < devices.length; line++) {
                LineBlockEntity device = devices[line] == null ? null : find(line);
                exchange.hook(line, device != null && device.isOffHook());
            }
            send(exchange.takeOutput());
        }
    }

    private void takePower() {
        boolean mains = mains().isPresent();
        if (mains && isCharging()) {
            battery = Math.min(ExchangeBatteryItem.CAPACITY, battery + CHARGING_WATTS * CHARGING_EFFICIENCY * HOURS_PER_TICK);
            setChanged();
        } else if (!mains && on && battery > 0) {
            battery = Math.max(0, battery - load() * HOURS_PER_TICK);
            setChanged();
        }
        boolean powered = mains || battery > 0 && (on || ticksSinceLoad >= WAKE_PATIENCE);
        if (powered != on) {
            on = powered;
            onBattery = false;
            if (on) {
                exchange.start();
            }
            level.setBlock(worldPosition, getBlockState().setValue(ExchangeBlock.ON, on), Block.UPDATE_CLIENTS);
        }
        if (on && onBattery == mains) {
            onBattery = !mains;
            reported = percent();
            exchange.say(mains ? "POWER MAINS" : "POWER BATTERY " + reported);
        } else if (on && onBattery && percent() <= reported - 10) {
            reported = percent();
            exchange.say("POWER BATTERY " + reported);
        }
    }

    Component describe() {
        if (!on) {
            return Component.translatable("message.tactcraft.exchange_off");
        }
        long phones = Arrays.stream(devices).filter(Objects::nonNull).count();
        Component state = Component.translatable("message.tactcraft." + (cable(0) == null ? "exchange_no_computer" : "exchange_status"),
                phones, Exchange.LINES);
        return battery < 0 ? state
                : Component.translatable("message.tactcraft." + (onBattery ? "exchange_on_battery" : "exchange_battery"), state, percent());
    }

    // ---- Parts ----

    void insertBattery(Player player, ItemStack stack) {
        if (battery >= 0) {
            Cables.say(player, "battery_taken");
            return;
        }
        battery = ExchangeBatteryItem.charge(stack);
        stack.consume(1, player);
        setChanged();
        Cables.click(level, worldPosition, 1.2F);
    }

    private ItemStack takeBattery() {
        ItemStack stack = Registry.EXCHANGE_BATTERY.toStack();
        stack.set(Registry.UPS_CHARGE.get(), battery);
        battery = -1;
        setChanged();
        return stack;
    }

    /** The screwdriver takes off the cable at a socket; at the back first the serial cable, then the battery. */
    void unscrew(Player player, int socket, boolean back) {
        ItemStack part = ItemStack.EMPTY;
        if (socket >= 0 && devices[socket] != null) {
            LineBlockEntity device = find(socket);
            if (device != null) {
                device.disconnect();
            } else {
                setDevice(socket, null);
            }
            part = Registry.PHONE_CABLE.toStack();
        } else if (back && pullSerial()) {
            part = Registry.SERIAL_CABLE.toStack();
        } else if (back && battery >= 0) {
            part = takeBattery();
        }
        if (!part.isEmpty()) {
            Cables.click(level, worldPosition, 0.8F);
            player.getInventory().placeItemBackInInventory(part);
        }
    }

    /** The block is broken: everything falls out. */
    void dismantle() {
        for (int line = 0; line < devices.length; line++) {
            if (devices[line] != null) {
                LineBlockEntity device = find(line);
                if (device != null) {
                    device.disconnect();
                }
                Cables.drop(level, worldPosition, Registry.PHONE_CABLE);
            }
        }
        if (pullSerial()) {
            Cables.drop(level, worldPosition, Registry.SERIAL_CABLE);
        }
        if (battery >= 0) {
            Block.popResource(level, worldPosition, takeBattery());
        }
    }

    // ---- Life of the block ----

    /** The client shows which sockets are taken. */
    @Override
    protected void saveCables(CompoundTag tag) {
        super.saveCables(tag);
        ListTag list = new ListTag();
        for (int line = 0; line < devices.length; line++) {
            if (devices[line] != null) {
                CompoundTag entry = new CompoundTag();
                entry.putByte("line", (byte) line);
                entry.put("to", NbtUtils.writeBlockPos(devices[line]));
                list.add(entry);
            }
        }
        tag.put("lines", list);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putDouble("battery", battery);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        Arrays.fill(devices, null);
        for (Tag entry : tag.getList("lines", Tag.TAG_COMPOUND)) {
            int line = ((CompoundTag) entry).getByte("line");
            if (line >= 0 && line < devices.length) {
                devices[line] = NbtUtils.readBlockPos((CompoundTag) entry, "to").orElse(null);
            }
        }
        battery = tag.contains("battery") ? Math.min(tag.getDouble("battery"), ExchangeBatteryItem.CAPACITY) : -1;
    }
}
