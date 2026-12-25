package tactcraft.mod.mobile;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import tactcraft.mod.Registry;
import tactcraft.mod.radio.Airwaves;
import tactcraft.mod.radio.CellSet;
import tactcraft.mod.radio.Mount;
import tactcraft.mod.telephone.Lines;
import tactcraft.radio.CellChannel;

/** The towers of the mobile networks in one dimension. Like repeaters they work without their chunk. */
public final class Towers extends SavedData {
    public static final int SECTORS = 3, MODULES = 5;
    private static final Factory<Towers> FACTORY = new Factory<>(Towers::new, Towers::load);
    private static final int CHECK_INTERVAL = 20;
    /** Carriers between the first ones of two sectors. */
    private static final int SECTOR_STEP = 2 * MODULES + 1;

    /**
     * What a technician sets.
     *
     * @param channel first carrier of the first sector
     */
    public record Settings(boolean on, boolean gsm, int channel, int watts) {
        private static final Codec<Settings> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.BOOL.fieldOf("on").forGetter(Settings::on), Codec.BOOL.fieldOf("gsm").forGetter(Settings::gsm),
                Codec.intRange(1, CellChannel.CARRIERS).fieldOf("channel").forGetter(Settings::channel),
                Codec.intRange(1, 40).fieldOf("watts").forGetter(Settings::watts)).apply(i, Settings::new));
    }

    /**
     * What the cabinet has.
     *
     * @param antennas one per sector, or empty
     * @param centre the switching centre at the end of its trunk
     * @param dishes the radio links on the way there
     */
    record Equipment(List<Optional<Mount>> antennas, int modules, boolean powered, Optional<BlockPos> centre, List<BlockPos> dishes) {
        private static final Equipment NONE = new Equipment(List.of(), 0, false, Optional.empty(), List.of());
        /** A list cannot hold gaps, so each antenna has its sector. */
        private record Sector(int index, Mount mount) {
            private static final Codec<Sector> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.INT.fieldOf("sector").forGetter(Sector::index),
                    Mount.CODEC.fieldOf("mount").forGetter(Sector::mount)).apply(i, Sector::new));
        }

        private static final Codec<List<Optional<Mount>>> ANTENNAS = Sector.CODEC.listOf().xmap(sectors -> {
            List<Optional<Mount>> list = new ArrayList<>(Arrays.asList(Optional.empty(), Optional.empty(), Optional.empty()));
            sectors.stream().filter(s -> s.index >= 0 && s.index < SECTORS).forEach(s -> list.set(s.index, Optional.of(s.mount)));
            return List.copyOf(list);
        }, list -> {
            List<Sector> sectors = new ArrayList<>();
            for (int i = 0; i < list.size(); i++) {
                int index = i;
                list.get(i).ifPresent(mount -> sectors.add(new Sector(index, mount)));
            }
            return sectors;
        });
        private static final Codec<Equipment> CODEC = RecordCodecBuilder.create(i -> i.group(
                ANTENNAS.fieldOf("antennas").forGetter(Equipment::antennas), Codec.INT.fieldOf("modules").forGetter(Equipment::modules),
                Codec.BOOL.fieldOf("powered").forGetter(Equipment::powered), BlockPos.CODEC.optionalFieldOf("centre").forGetter(Equipment::centre),
                BlockPos.CODEC.listOf().fieldOf("dishes").forGetter(Equipment::dishes)).apply(i, Equipment::new));

        boolean hasAntenna() { return antennas.stream().anyMatch(Optional::isPresent); }
    }

    public static final class Tower {
        private static final Codec<Tower> CODEC = RecordCodecBuilder.create(i -> i.group(BlockPos.CODEC.fieldOf("pos").forGetter(t -> t.pos),
                Settings.CODEC.fieldOf("settings").forGetter(t -> t.settings), Equipment.CODEC.fieldOf("equipment").forGetter(t -> t.equipment))
                .apply(i, Tower::new));

        private final BlockPos pos;
        private Settings settings;
        private Equipment equipment;
        private boolean onBattery;
        private final List<CellSet> cells = new ArrayList<>();

        private Tower(BlockPos pos, Settings settings, Equipment equipment) {
            this.pos = pos;
            this.settings = settings;
            this.equipment = equipment;
        }

        public BlockPos pos() { return pos; }

        public Settings settings() { return settings; }

        Equipment equipment() { return equipment; }

        /** Its mains have failed and batteries keep it on. */
        boolean isOnBattery() { return onBattery; }

        void setOnBattery(boolean on) { onBattery = on; }

        public boolean isWorking() { return !cells.isEmpty(); }

        /** Telephones that have a channel here. */
        public int busySlots() { return cells().stream().mapToInt(CellSet::busySlots).sum(); }

        List<CellSet> cells() { return cells; }

        boolean serves(CellSet cell) { return cells.contains(cell); }

        /** Its switching centre when it can be used, or null. Wakes it if need be. */
        SwitchBlockEntity network(ServerLevel level) {
            BlockPos centre = equipment.centre.orElse(null);
            Lines.wake(level, centre);
            return centre != null && level.isLoaded(centre) && level.getBlockEntity(centre) instanceof SwitchBlockEntity found && found.isOn()
                    && found.isPeer(pos) && Dishes.areUp(level, equipment.dishes) ? found : null;
        }

        private void close() {
            cells.forEach(CellSet::close);
            cells.clear();
        }

        private void tick(ServerLevel level) {
            boolean ready = settings.on && equipment.powered && equipment.modules > 0 && equipment.centre.isPresent() && equipment.hasAntenna();
            if (!ready) {
                close();
            } else if (cells.isEmpty()) {
                open(level);
            }
        }

        /** Shares the modules among the sectors that have an antenna. */
        private void open(ServerLevel level) {
            int sectors = (int) equipment.antennas.stream().filter(Optional::isPresent).count(), n = 0;
            for (int i = 0; i < equipment.antennas.size(); i++) {
                Mount mount = equipment.antennas.get(i).orElse(null);
                if (mount == null) {
                    continue;
                }
                int modules = equipment.modules / sectors + (n < equipment.modules % sectors ? 1 : 0);
                n++;
                if (modules > 0) {
                    int channel = (settings.channel - 1 + i * SECTOR_STEP) % CellChannel.CARRIERS + 1;
                    cells.add(Airwaves.of(level).openCell(mount.point(), mount.antenna(935 + 0.2 * channel), settings.gsm, channel, modules, settings.watts, this));
                }
            }
        }
    }

    private final Map<BlockPos, Tower> towers = new HashMap<>();

    public static void register() {
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                of(level).tick(level);
            }
        });
    }

    public static Towers of(ServerLevel level) { return level.getDataStorage().computeIfAbsent(FACTORY, "tactcraft_towers"); }

    /** Returns null when there is no tower. */
    public Tower get(BlockPos pos) { return towers.get(pos); }

    /** The tower with this cabinet, a new one if need be. Neighbours start with different channels. */
    Tower at(BlockPos pos) {
        return towers.computeIfAbsent(pos.immutable(), p -> {
            setDirty();
            return new Tower(p, new Settings(true, true, Math.floorMod(p.hashCode() * 31, CellChannel.CARRIERS) + 1, 20), Equipment.NONE);
        });
    }

    void set(BlockPos pos, Settings settings, Equipment equipment) {
        Tower tower = at(pos);
        if (!settings.equals(tower.settings) || !equipment.equals(tower.equipment)) {
            tower.settings = settings;
            tower.equipment = equipment;
            tower.close();
            setDirty();
        }
    }

    void remove(BlockPos pos) {
        Tower tower = towers.remove(pos);
        if (tower != null) {
            tower.close();
            setDirty();
        }
    }

    private void tick(ServerLevel level) {
        if (!towers.isEmpty() && level.getGameTime() % CHECK_INTERVAL == 0) {
            for (BlockPos pos : List.copyOf(towers.keySet())) {
                if (level.isLoaded(pos) && !level.getBlockState(pos).is(Registry.BTS_CABINET.get())) {
                    remove(pos);
                }
            }
        }
        towers.values().forEach(tower -> tower.tick(level));
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        Tower.CODEC.listOf().encodeStart(NbtOps.INSTANCE, new ArrayList<>(towers.values())).ifSuccess(list -> tag.put("towers", list));
        return tag;
    }

    private static Towers load(CompoundTag tag, HolderLookup.Provider registries) {
        Towers result = new Towers();
        Tower.CODEC.listOf().parse(NbtOps.INSTANCE, tag.get("towers")).result().ifPresent(list -> list.forEach(t -> result.towers.put(t.pos, t)));
        return result;
    }
}
