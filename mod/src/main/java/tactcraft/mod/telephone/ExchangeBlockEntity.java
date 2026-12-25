package tactcraft.mod.telephone;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import tactcraft.mod.mobile.Dishes;
import tactcraft.mod.mobile.SwitchBlockEntity;
import tactcraft.mod.power.Backup;
import tactcraft.mod.power.MainsPower;
import tactcraft.telephone.Exchange;
import tactcraft.telephone.Modem;
import tactcraft.telephone.Tone;

/** Connects an {@link Exchange} to its telephones, its computer, the mains and its battery. */
public final class ExchangeBlockEntity extends SerialDeviceBlockEntity implements TrunkEnd {
    /** The port at the back that goes to another exchange. The others are the lines. */
    public static final int TRUNK = Exchange.LINES;
    private static final double IDLE_WATTS = 40, WATTS_PER_LINE = 3, WATTS_PER_BELL = 8, CHARGING_WATTS = 40, CHARGING_EFFICIENCY = 0.85;
    private static final double HOURS_PER_TICK = 1 / 72_000.0;
    /** After a chunk loads, its power network needs a moment. */
    private static final int WAKE_PATIENCE = 100;

    private final Exchange exchange = new Exchange();
    private final Wires wires = new Wires();
    /** What is at the far end of each line, however long it is. */
    private final BlockPos[] devices = new BlockPos[Exchange.LINES];
    private final boolean[] broken = new boolean[Exchange.LINES];
    /** The exchange at the other end of the trunk, or null. */
    private BlockPos trunk;
    /** Radio links on the way there. */
    private List<BlockPos> dishes = List.of();
    /** Wh, or less than 0 without a battery. */
    private double battery = -1;
    private boolean on;
    private boolean onBattery;
    private int reported;
    private int ticksSinceLoad;

    public ExchangeBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.EXCHANGE_ENTITY.get(), pos, state, new MainsPower.Inlet(12, 3, 15));
    }

    private final Backup backup = new Backup(this);

    private double load() {
        return IDLE_WATTS + WATTS_PER_LINE * exchange.busyLines() + WATTS_PER_BELL * exchange.ringingLines();
    }

    private boolean isCharging() { return battery >= 0 && battery < ExchangeBatteryItem.CAPACITY; }

    @Override
    protected double demand() { return load() + (isCharging() ? CHARGING_WATTS : 0) + backup.chargingWatts(); }

    @Override
    protected boolean isWorking() { return on; }

    public boolean isOn() { return on; }

    private int percent() { return backup.isOnBattery() ? backup.percent() : (int) Math.ceil(100 * battery / ExchangeBatteryItem.CAPACITY); }

    // ---- Lines ----

    /** The telephone or modem at the end of a line, or null. */
    public BlockPos device(int line) { return devices[line]; }

    @Override
    public Wires wires() { return wires; }

    /** The port whose cable takes up a socket: its own, or the first of the twelve of a thick cable. */
    private int portOf(int line) {
        int first = line / Wire.MULTI.cores * Wire.MULTI.cores;
        Wires.Cable cable = wires.get(first);
        return cable != null && cable.wire() == Wire.MULTI ? first : line;
    }

    /** Whether there is a plug in the socket of a line. */
    public boolean isTaken(int line) { return wires.get(portOf(line)) != null; }

    private boolean isFree(Wire wire, int first) {
        for (int line = first; line < first + wire.cores; line++) {
            if (isTaken(line)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public int choose(Wire wire, int pointed, WirePoint from) {
        if (wire == Wire.TRUNK) {
            return wires.get(TRUNK) == null ? TRUNK : -1;
        }
        if (pointed >= 0 && pointed < Exchange.LINES) {
            int port = pointed / wire.cores * wire.cores;
            return isFree(wire, port) ? port : -1;
        }
        for (int port = 0; port < Exchange.LINES; port += wire.cores) {
            if (isFree(wire, port)) {
                return port;
            }
        }
        return -1;
    }

    @Override
    public Core through(int port, int core) { return null; }

    @Override
    public Socket socket(int port) {
        Direction facing = getBlockState().getValue(ExchangeBlock.FACING);
        return port == TRUNK ? new Socket(ExchangeSockets.trunk(facing), facing.getOpposite(), true)
                : new Socket(ExchangeSockets.socket(facing, port), facing, true);
    }

    @Override
    public void wiresChanged() { changed(); }

    @Override
    public boolean isTrunk(int port) { return port == TRUNK; }

    @Override
    public void setPeer(int port, BlockPos other, List<BlockPos> through) {
        trunk = other;
        dishes = List.copyOf(through);
        changed();
    }

    /** The mobile network at the trunk when it works, or null. */
    private SwitchBlockEntity mobile() {
        return trunk != null && level.isLoaded(trunk) && level.getBlockEntity(trunk) instanceof SwitchBlockEntity found && found.isOn()
                && found.isPeer(worldPosition) && Dishes.areUp(level, dishes) ? found : null;
    }

    /** Hardware of the exchange, for the mobile network. */
    public Exchange hardware() { return exchange; }

    /** The player at the telephone of a line, or null. */
    public UUID userOn(int channel) {
        int line = exchange.lineOfChannel(channel);
        return line >= 0 && find(line) instanceof PhoneBlockEntity phone ? phone.user() : null;
    }

    /** The player with a mobile telephone that a line talks to, or null. */
    UUID mobileUser(int line) {
        int peer = on ? exchange.peer(line) : -1;
        SwitchBlockEntity mobile = peer < Exchange.LINES ? null : mobile();
        return mobile == null ? null : mobile.userOn(peer - Exchange.LINES);
    }

    /** The exchange at the other end of the trunk when it works, or null. */
    private ExchangeBlockEntity other() {
        return trunk != null && level.isLoaded(trunk) && level.getBlockEntity(trunk) instanceof ExchangeBlockEntity other && other.on
                && worldPosition.equals(other.trunk) && Dishes.areUp(level, dishes) ? other : null;
    }

    /** A pole on the way is gone, or somebody has cut the cable there. */
    void setBroken(int line, boolean now) {
        broken[line] = now;
        if (now && on) {
            exchange.say("LINE " + (line + 1) + " BROKEN");
        }
    }

    void setDevice(int line, BlockPos pos) {
        devices[line] = pos;
        exchange.hook(line, false);
        if (pos != null && broken[line]) {
            broken[line] = false;
            exchange.say("LINE " + (line + 1) + " REPAIRED");
        }
        changed();
    }

    /** The device of a line when its chunk is loaded, or null. */
    private LineDevice find(int line) {
        BlockPos pos = devices[line];
        return pos != null && level.isLoaded(pos) && level.getBlockEntity(pos) instanceof LineDevice device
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
    LineDevice peer(int line) {
        int peer = on ? exchange.peer(line) : -1;
        if (peer < Exchange.LINES) {
            return peer < 0 ? null : find(peer);
        }
        ExchangeBlockEntity other = other();
        int far = other == null ? -1 : other.exchange.lineOfChannel(peer - Exchange.LINES);
        return far < 0 ? null : other.find(far);
    }

    /** The modem that a line talks to, on a line or in a cradle for mobile telephones, or null. */
    Modem peerModem(int line) {
        int peer = on ? exchange.peer(line) : -1;
        SwitchBlockEntity mobile = peer < Exchange.LINES ? null : mobile();
        return mobile != null ? mobile.modemOn(peer - Exchange.LINES) : peer(line) instanceof PhoneModemBlockEntity other ? other.modem() : null;
    }

    /** The modem on a line that a channel of the trunk is linked to, or null. */
    public Modem modemOn(int channel) {
        int line = exchange.lineOfChannel(channel);
        return line >= 0 && find(line) instanceof PhoneModemBlockEntity found ? found.modem() : null;
    }

    /** Whether a line is linked to another one, here or over the trunk. */
    boolean isConnected(int line) {
        int peer = on ? exchange.peer(line) : -1;
        SwitchBlockEntity mobile = peer < Exchange.LINES ? null : mobile();
        if (mobile != null) {
            return mobile.hardware().subscriber(peer - Exchange.LINES) != null;
        }
        ExchangeBlockEntity other = peer < Exchange.LINES ? null : other();
        return peer >= 0 && (peer < Exchange.LINES || other != null && other.exchange.lineOfChannel(peer - Exchange.LINES) >= 0);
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
            SwitchBlockEntity mobile = mobile();
            exchange.trunk(mobile != null || other() != null, mobile == null ? null : mobile.hardware());
            if (exchange.busyLines() > 0) {
                Lines.wake(level, trunk);
            }
            for (int line = 0; line < devices.length; line++) {
                LineDevice device = devices[line] == null ? null : find(line);
                exchange.hook(line, device != null && device.isOffHook());
            }
            send(exchange.takeOutput());
        }
    }

    private void takePower() {
        boolean mains = mains().isPresent(), cabinet = backup.tick(mains, on ? load() : 0) && !mains;
        if (mains && isCharging()) {
            battery = Math.min(ExchangeBatteryItem.CAPACITY, battery + CHARGING_WATTS * CHARGING_EFFICIENCY * HOURS_PER_TICK);
            setChanged();
        } else if (!mains && !cabinet && on && battery > 0) {
            battery = Math.max(0, battery - load() * HOURS_PER_TICK);
            setChanged();
        }
        boolean powered = mains || cabinet || battery > 0 && (on || ticksSinceLoad >= WAKE_PATIENCE);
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
        return battery < 0 && !onBattery ? state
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
        ItemStack stack = ExchangeBatteryItem.withCharge(battery);
        battery = -1;
        setChanged();
        return stack;
    }

    /** The screwdriver takes off the cable at a socket; at the back first the serial cable, then the battery. */
    void unscrew(Player player, int socket, boolean back, boolean atTrunk) {
        if (socket >= 0 && Lines.unscrew(player, this, portOf(socket)) || atTrunk && Lines.unscrew(player, this, TRUNK)) {
            return;
        }
        ItemStack part = ItemStack.EMPTY;
        if (back && pullSerial()) {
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
        Lines.dismantle(this);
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
        wires.save(tag);
        if (trunk != null) {
            tag.put("trunk", NbtUtils.writeBlockPos(trunk));
            tag.putLongArray("dishes", dishes.stream().map(BlockPos::asLong).toList());
        }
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
        trunk = NbtUtils.readBlockPos(tag, "trunk").orElse(null);
        dishes = Arrays.stream(tag.getLongArray("dishes")).mapToObj(BlockPos::of).toList();
        if (!wires.load(tag)) {  // from before there were poles
            for (int line = 0; line < devices.length; line++) {
                if (devices[line] != null) {
                    wires.put(line, new Wires.Cable(devices[line], 0, Wire.SINGLE));
                }
            }
        }
        battery = tag.contains("battery") ? Math.min(tag.getDouble("battery"), ExchangeBatteryItem.CAPACITY) : -1;
    }
}
