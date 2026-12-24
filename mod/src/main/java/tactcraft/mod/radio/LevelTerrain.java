package tactcraft.mod.radio;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.Tags;
import tactcraft.radio.Material;
import tactcraft.radio.Terrain;

/**
 * Reads the world from the radio thread. Chunks that are loaded are read directly: a block that changes at that very
 * moment gives the old or the new answer, and either will do. Of other chunks only the average height is known, and of
 * those that nobody has visited nothing, so they count as flat land at sea level.
 */
final class LevelTerrain implements Terrain {
    private final ServerLevel level;
    private final Map<Long, LevelChunk> chunks = new ConcurrentHashMap<>();
    private final Map<BlockState, Material> materials = new ConcurrentHashMap<>();
    private final RememberedHeights remembered;
    private final int seaLevel;

    LevelTerrain(ServerLevel level) {
        this.level = level;
        seaLevel = level.getSeaLevel();
        remembered = level.getDataStorage().computeIfAbsent(RememberedHeights.FACTORY, "tactcraft_heights");
    }

    void loaded(LevelChunk chunk) {
        chunks.put(chunk.getPos().toLong(), chunk);
        remember(chunk);
    }

    void unloaded(LevelChunk chunk) {
        remember(chunk);
        chunks.remove(chunk.getPos().toLong(), chunk);
    }

    private void remember(LevelChunk chunk) {
        int sum = 0;
        for (int i = 0; i < 16; i++) {
            sum += chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, i % 4 * 4 + 2, i / 4 * 4 + 2) + 1;
        }
        remembered.put(chunk.getPos().x, chunk.getPos().z, sum / 16);
    }

    @Override
    public double surface(int x, int z) {
        LevelChunk chunk = chunks.get(ChunkPos.asLong(x >> 4, z >> 4));
        if (chunk != null) {
            return chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15) + 1;
        }
        return remembered.get(x >> 4, z >> 4, seaLevel);
    }

    @Override
    public Material material(int x, int y, int z) {
        LevelChunk chunk = level.isOutsideBuildHeight(y) ? null : chunks.get(ChunkPos.asLong(x >> 4, z >> 4));
        if (chunk == null) {
            return Material.AIR;
        }
        BlockState state = chunk.getSection(chunk.getSectionIndex(y)).getBlockState(x & 15, y & 15, z & 15);
        return state.isAir() ? Material.AIR : materials.computeIfAbsent(state, LevelTerrain::classify);
    }

    private static Material classify(BlockState state) {
        if (state.is(BlockTags.LEAVES)) {
            return Material.FOLIAGE;
        }
        if (state.getFluidState().is(FluidTags.WATER)) {
            return Material.WATER;
        }
        if (state.is(Tags.Blocks.GLASS_BLOCKS) || state.is(Tags.Blocks.GLASS_PANES)) {
            return Material.GLASS;
        }
        if (!state.canOcclude()) {
            return Material.AIR;  // plants, masts, furniture: too little to matter
        }
        SoundType sound = state.getSoundType();
        if (sound == SoundType.METAL || sound == SoundType.COPPER || sound == SoundType.NETHERITE_BLOCK || sound == SoundType.ANVIL) {
            return Material.METAL;
        }
        if (state.is(BlockTags.MINEABLE_WITH_AXE) || state.is(BlockTags.WOOL)) {
            return Material.WOOD;
        }
        return state.is(BlockTags.MINEABLE_WITH_SHOVEL) ? Material.EARTH : Material.STONE;
    }
}
