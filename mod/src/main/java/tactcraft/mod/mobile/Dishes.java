package tactcraft.mod.mobile;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import tactcraft.mod.radio.Airwaves;
import tactcraft.mod.radio.DishLink;

/** The microwave dishes of one dimension. Like towers they work without their chunk. */
public final class Dishes extends SavedData {
    private static final Factory<Dishes> FACTORY = new Factory<>(Dishes::new, Dishes::load);

    static final class Dish {
        private static final Codec<Dish> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(d -> d.pos), BlockPos.CODEC.optionalFieldOf("other").forGetter(d -> Optional.ofNullable(d.other)),
                Codec.BOOL.fieldOf("powered").forGetter(d -> d.powered)).apply(i, (pos, other, powered) -> {
                    Dish dish = new Dish(pos);
                    dish.other = other.orElse(null);
                    dish.powered = powered;
                    return dish;
                }));

        private final BlockPos pos;
        private BlockPos other;
        private boolean powered;
        private DishLink link;

        private Dish(BlockPos pos) { this.pos = pos; }

        private void close() {
            if (link != null) {
                link.close();
                link = null;
            }
        }
    }

    private final Map<BlockPos, Dish> dishes = new HashMap<>();

    static Dishes of(ServerLevel level) { return level.getDataStorage().computeIfAbsent(FACTORY, "tactcraft_dishes"); }

    private Dish at(BlockPos pos) { return dishes.computeIfAbsent(pos.immutable(), Dish::new); }

    void set(BlockPos pos, BlockPos other, boolean powered) {
        Dish dish = at(pos);
        if (!java.util.Objects.equals(other, dish.other)) {
            dish.close();
            dish.other = other;
            setDirty();
        }
        if (dish.powered != powered) {
            dish.powered = powered;
            setDirty();
        }
    }

    void remove(BlockPos pos) {
        Dish dish = dishes.remove(pos);
        if (dish != null) {
            dish.close();
            setDirty();
        }
    }

    /** By how much the signal between a dish and its partner is stronger than needed, dB; null while that is not known. */
    Double reserve(ServerLevel level, BlockPos pos) {
        Dish dish = dishes.get(pos), other = dish == null || dish.other == null ? null : dishes.get(dish.other);
        if (other == null || !pos.equals(other.other)) {
            return null;
        }
        Dish keeper = pos.compareTo(other.pos) < 0 ? dish : other;  // one of the two watches the way
        if (keeper.link == null) {
            keeper.link = Airwaves.of(level).openLink(Airwaves.point(keeper.pos), Airwaves.point(keeper.other));
        }
        return keeper.link.reserve();
    }

    private boolean isUp(ServerLevel level, BlockPos pos) {
        Dish dish = dishes.get(pos);
        Double reserve = dish != null && dish.powered ? reserve(level, pos) : null;
        return reserve != null && reserve > 0;
    }

    /** Whether all radio links on a way work. */
    public static boolean areUp(Level level, List<BlockPos> way) {
        return way.isEmpty() || level instanceof ServerLevel server && way.stream().allMatch(pos -> of(server).isUp(server, pos));
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        Dish.CODEC.listOf().encodeStart(NbtOps.INSTANCE, new ArrayList<>(dishes.values())).ifSuccess(list -> tag.put("dishes", list));
        return tag;
    }

    private static Dishes load(CompoundTag tag, HolderLookup.Provider registries) {
        Dishes result = new Dishes();
        Dish.CODEC.listOf().parse(NbtOps.INSTANCE, tag.get("dishes")).result().ifPresent(list -> list.forEach(d -> result.dishes.put(d.pos, d)));
        return result;
    }
}
