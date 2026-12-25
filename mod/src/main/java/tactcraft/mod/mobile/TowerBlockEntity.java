package tactcraft.mod.mobile;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import tactcraft.mod.Registry;
import tactcraft.mod.block.AntennaBlock;
import tactcraft.mod.block.Cables;
import tactcraft.mod.mobile.Towers.Equipment;
import tactcraft.mod.mobile.Towers.Settings;
import tactcraft.mod.mobile.Towers.Tower;
import tactcraft.mod.power.Backup;
import tactcraft.mod.power.MainsPower;
import tactcraft.mod.radio.CellSet;
import tactcraft.mod.radio.DeviceConsole;
import tactcraft.mod.radio.Mount;
import tactcraft.mod.radio.RadioDeviceBlockEntity;
import tactcraft.mod.telephone.ExchangeSockets;
import tactcraft.mod.telephone.Lines;
import tactcraft.mod.telephone.TrunkEnd;
import tactcraft.mod.telephone.Wire;
import tactcraft.mod.telephone.WirePoint;
import tactcraft.mod.telephone.Wires;
import tactcraft.radio.CellChannel;

/** The cabinet at the foot of a tower: three antennas, up to five carrier modules, a trunk to the switching centre. */
public final class TowerBlockEntity extends RadioDeviceBlockEntity implements TrunkEnd {
    private static final double BACK = 14.6;
    private static final String HELP = """
            CHAN 1-124    first carrier; neighbours need others
            MODE GSM|1G   what telephones it serves
            POWER 1-40    watts of each carrier
            ON, OFF       switch it
            STATUS        how it is set and who uses it""".replace("\n", "\r\n");

    private final Wires wires = new Wires();
    private final DeviceConsole console = new DeviceConsole(this::command);
    private BlockPos centre;
    private List<BlockPos> dishes = List.of();
    private final Backup backup = new Backup(this);
    private int modules;

    public TowerBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.TOWER_ENTITY.get(), pos, state, new MainsPower.Inlet(11.2, 3, BACK, MainsPower.Plug.THREE_PHASE), new Vec3(8, 4, BACK),
                new Vec3(5, 13, BACK), new Vec3(8, 13, BACK), new Vec3(11, 13, BACK));
    }

    public Tower tower() { return Towers.of((ServerLevel) level).at(worldPosition); }

    @Override
    protected double demand() { return load() + backup.chargingWatts(); }

    private double load() {
        Tower tower = level instanceof ServerLevel server ? Towers.of(server).get(worldPosition) : null;
        if (tower == null) {
            return 0;
        }
        int busy = tower.busySlots();
        return 120 + 180 * modules + (tower.isWorking() ? tower.cells().size() * tower.settings().watts() * 4 : 0) + 20 * busy;
    }

    // ---- Cables ----

    @Override
    public boolean takes(AntennaBlock.Kind kind) { return kind.isCell(); }

    @Override
    public Wires wires() { return wires; }

    @Override
    public int choose(Wire wire, int pointed, WirePoint from) { return wire == Wire.TRUNK && wires.get(0) == null ? 0 : -1; }

    @Override
    public Core through(int port, int core) { return null; }

    @Override
    public Socket socket(int port) {
        Direction facing = getBlockState().getValue(TowerBlock.FACING);
        return new Socket(ExchangeSockets.place(facing, 5, 4, BACK), facing.getOpposite(), true);
    }

    @Override
    public void wiresChanged() { changed(); }

    @Override
    public void setPeer(int port, BlockPos pos, List<BlockPos> way) {
        centre = pos;
        dishes = List.copyOf(way);
        changed();
    }

    // ---- Work ----

    /** The tower goes on by itself, also when this chunk is gone. */
    @Override
    protected void close() { }

    private void set(Settings settings) {
        Tower tower = tower();
        List<Optional<Mount>> antennas = new ArrayList<>();
        for (int i = 0; i < Towers.SECTORS; i++) {
            BlockPos antenna = antennaPos(i);
            Optional<Mount> before = i < tower.equipment().antennas().size() ? tower.equipment().antennas().get(i) : Optional.empty();
            antennas.add(antenna == null ? Optional.empty() : level.isLoaded(antenna) ? Optional.ofNullable(mount(i)) : before);
        }
        boolean power = backup.isPowered() || !isSettled() && tower.equipment().powered();
        Towers.of((ServerLevel) level).set(worldPosition, settings, new Equipment(List.copyOf(antennas), modules, power, Optional.ofNullable(centre), dishes));
    }

    @Override
    protected void serverTick() {
        super.serverTick();
        Tower tower = tower();
        backup.tick(mains().isPresent(), load());
        tower.setOnBattery(backup.isOnBattery());
        set(tower.settings());
        TowerBlock.Lamp lamp = !tower.equipment().powered() || !tower.settings().on() ? TowerBlock.Lamp.OFF
                : tower.isWorking() && Dishes.areUp(level, dishes) ? TowerBlock.Lamp.ON : TowerBlock.Lamp.ALARM;
        if (isCheckTime(this) && getBlockState().getValue(TowerBlock.LAMP) != lamp) {
            level.setBlock(worldPosition, getBlockState().setValue(TowerBlock.LAMP, lamp), Block.UPDATE_CLIENTS);
        }
    }

    Component describe() {
        Tower tower = tower();
        Settings s = tower.settings();
        String key = !backup.isPowered() ? "radio_no_power" : !s.on() ? "tower_off" : modules == 0 ? "tower_no_module"
                : !tower.equipment().hasAntenna() ? "tower_no_antenna" : centre == null ? "tower_no_centre" : "tower_status";
        return Component.translatable("message.tactcraft." + key, s.gsm() ? "GSM" : "1G", s.channel(),
                tower.busySlots(), tower.cells().stream().mapToInt(CellSet::capacity).sum());
    }

    // ---- Parts ----

    void insertModule(Player player, ItemStack stack) {
        if (modules >= Towers.MODULES) {
            Cables.say(player, "tower_full");
            return;
        }
        modules++;
        stack.consume(1, player);
        changed();
        Cables.click(level, worldPosition, 1.2F);
        player.displayClientMessage(Component.translatable("message.tactcraft.tower_modules", modules, Towers.MODULES), true);
    }

    /** The screwdriver takes off a cable: the trunk where it points at it, else antennas and the computer, and at last modules. */
    void unscrew(Player player, Vec3 at) {
        Direction facing = getBlockState().getValue(TowerBlock.FACING);
        if (at.distanceTo(ExchangeSockets.place(facing, 5, 4, BACK)) < 0.1 && Lines.unscrew(player, this, 0)) {
            return;
        }
        var cable = pullCable();
        if (cable == null && Lines.unscrew(player, this, 0) || cable == null && modules == 0) {
            return;
        }
        ItemStack part = cable != null ? cable.toStack() : Registry.BTS_CARRIER_MODULE.toStack();
        if (cable == null) {
            modules--;
            changed();
        }
        Cables.click(level, worldPosition, 0.8F);
        player.getInventory().placeItemBackInInventory(part);
    }

    void dismantle() {
        Lines.dismantle(this);
        if (modules > 0) {
            Block.popResource(level, worldPosition, new ItemStack(Registry.BTS_CARRIER_MODULE.get(), modules));
            modules = 0;
        }
    }

    // ---- The service port ----

    @Override
    protected boolean isWorking() { return backup.isPowered(); }

    @Override
    protected void receive(byte[] characters) { send(console.receive(characters)); }

    private String command(String[] words) {
        Settings s = tower().settings();
        double value = DeviceConsole.number(words, 1);
        switch (words[0]) {
            case "HELP", "?" -> { return HELP; }
            case "STATUS" -> { }
            case "ON", "OFF" -> set(new Settings(words[0].equals("ON"), s.gsm(), s.channel(), s.watts()));
            case "CHAN" -> {
                if (!(value >= 1 && value <= CellChannel.CARRIERS)) {
                    return "? 1 to 124";
                }
                set(new Settings(s.on(), s.gsm(), (int) value, s.watts()));
            }
            case "POWER" -> {
                if (!(value >= 1 && value <= 40)) {
                    return "? 1 to 40 watts";
                }
                set(new Settings(s.on(), s.gsm(), s.channel(), (int) value));
            }
            case "MODE" -> {
                String mode = words.length > 1 ? words[1] : "";
                if (!mode.equals("GSM") && !mode.equals("1G")) {
                    return "? GSM or 1G";
                }
                set(new Settings(s.on(), mode.equals("GSM"), s.channel(), s.watts()));
            }
            default -> { return null; }
        }
        Tower tower = tower();
        s = tower.settings();
        StringBuilder out = new StringBuilder((s.gsm() ? "GSM" : "1G") + "  CHAN " + s.channel()
                + String.format(Locale.ROOT, " (%.1f MHZ)", 935 + 0.2 * s.channel()) + "  POWER " + s.watts() + " W  MODULES " + modules);
        if (backup.isOnBattery()) {
            out.append("\r\nPOWER BATTERY ").append(backup.percent());
        }
        int sector = 0;
        for (CellSet cell : tower.cells()) {
            out.append("\r\nSECTOR ").append(++sector).append("  ").append(cell.busySlots()).append(" OF ").append(cell.capacity()).append(" CHANNELS BUSY");
        }
        return out.append("\r\n").append(!s.on() ? "OFF" : modules == 0 ? "NO MODULES" : !tower.equipment().hasAntenna() ? "NO ANTENNA"
                : centre == null ? "NO TRUNK" : Dishes.areUp(level, dishes) ? "READY" : "RADIO LINK DOWN").toString();
    }

    // ---- Saving ----

    @Override
    protected void saveCables(CompoundTag tag) {
        super.saveCables(tag);
        wires.save(tag);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("modules", modules);
        if (centre != null) {
            tag.putLong("centre", centre.asLong());
            tag.putLongArray("dishes", dishes.stream().map(BlockPos::asLong).toList());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        wires.load(tag);
        modules = Math.clamp(tag.getInt("modules"), 0, Towers.MODULES);
        centre = tag.contains("centre") ? BlockPos.of(tag.getLong("centre")) : null;
        dishes = java.util.Arrays.stream(tag.getLongArray("dishes")).mapToObj(BlockPos::of).toList();
    }
}
