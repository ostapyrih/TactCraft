package tactcraft.mod.radio;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Average height of every chunk that was ever loaded, so that hills between two bases count while nobody is there.
 * Two bytes per chunk. The server thread writes, the radio thread reads.
 */
final class RememberedHeights extends SavedData {
    static final Factory<RememberedHeights> FACTORY = new Factory<>(RememberedHeights::new, RememberedHeights::load);
    private static final int SIDE = 32;
    private static final short UNKNOWN = Short.MIN_VALUE;

    /** By region of 32 by 32 chunks. */
    private final Map<Long, short[]> regions = new ConcurrentHashMap<>();

    void put(int x, int z, int height) {
        short[] region = regions.computeIfAbsent(ChunkPos.asLong(x >> 5, z >> 5), key -> {
            short[] heights = new short[SIDE * SIDE];
            Arrays.fill(heights, UNKNOWN);
            return heights;
        });
        int index = (x & 31) + (z & 31) * SIDE;
        if (region[index] != height) {
            region[index] = (short) height;
            setDirty();
        }
    }

    int get(int x, int z, int fallback) {
        short[] region = regions.get(ChunkPos.asLong(x >> 5, z >> 5));
        short height = region == null ? UNKNOWN : region[(x & 31) + (z & 31) * SIDE];
        return height == UNKNOWN ? fallback : height;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        regions.forEach((key, heights) -> {
            ByteBuffer bytes = ByteBuffer.allocate(heights.length * 2);
            bytes.asShortBuffer().put(heights);
            CompoundTag region = new CompoundTag();
            region.putLong("region", key);
            region.putByteArray("heights", bytes.array());
            list.add(region);
        });
        tag.put("regions", list);
        return tag;
    }

    private static RememberedHeights load(CompoundTag tag, HolderLookup.Provider registries) {
        RememberedHeights result = new RememberedHeights();
        for (Tag entry : tag.getList("regions", Tag.TAG_COMPOUND)) {
            CompoundTag region = (CompoundTag) entry;
            byte[] bytes = region.getByteArray("heights");
            if (bytes.length == SIDE * SIDE * 2) {
                short[] heights = new short[SIDE * SIDE];
                ByteBuffer.wrap(bytes).asShortBuffer().get(heights);
                result.regions.put(region.getLong("region"), heights);
            }
        }
        return result;
    }
}
