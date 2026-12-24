package tactcraft.radio;

import java.util.HashMap;
import java.util.Map;
import java.util.function.IntBinaryOperator;

/** Stone up to a given height, with single blocks placed on top. */
final class FlatWorld implements Terrain {
    static final int GROUND = 64;
    final IntBinaryOperator height;
    final Map<Point, Material> blocks = new HashMap<>();

    FlatWorld() { this((x, z) -> GROUND); }

    FlatWorld(IntBinaryOperator height) { this.height = height; }

    void fill(int x1, int y1, int z1, int x2, int y2, int z2, Material material) {
        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) {
                    blocks.put(new Point(x, y, z), material);
                }
            }
        }
    }

    @Override
    public double surface(int x, int z) {
        int top = height.applyAsInt(x, z);
        if (!blocks.isEmpty()) {
            for (int y = top + 40; y >= top; y--) {
                if (blocks.getOrDefault(new Point(x, y, z), Material.AIR) != Material.AIR) {
                    return y + 1;
                }
            }
        }
        return top;
    }

    @Override
    public Material material(int x, int y, int z) {
        Material block = blocks.isEmpty() ? null : blocks.get(new Point(x, y, z));
        return block != null ? block : y < height.applyAsInt(x, z) ? Material.STONE : Material.AIR;
    }
}
