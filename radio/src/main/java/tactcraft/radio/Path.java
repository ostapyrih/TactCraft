package tactcraft.radio;

/**
 * What the ground between two places does to a signal. Expensive to work out, so {@link Ether} remembers it.
 *
 * @param obstacleDb loss in walls and behind hills
 * @param heightA height of the first antenna above the average ground on the way, in blocks
 */
record Path(double obstacleDb, double heightA, double heightB) {
    /** How far from an antenna every single block counts. */
    static final int NEAR = 32;
    private static final int MIDDLE = 64;
    private static final double OPAQUE_DB = 200;

    static Path compute(Terrain terrain, Point a, Point b, double mhz, double metresPerBlock) {
        double[] losses = new double[Material.values().length];
        for (Material material : Material.values()) {
            losses[material.ordinal()] = material.loss(mhz);
        }
        double distance = a.distance(b);
        double horizontal = a.horizontalDistance(b);
        double wave = 299.792458 / mhz / metresPerBlock;

        // Way one: straight through whatever is near the antennas and over the hills in between.
        double near = Math.min(NEAR, distance / 2);
        double fraction = distance == 0 ? 0 : near / distance;
        double through = walls(terrain, a, b, near, losses) + walls(terrain, b, a, near, losses);
        Profile profile = Profile.of(terrain, a, b, horizontal);
        double ground = profile.average();
        if (distance > 2 * NEAR) {
            through += profile.hills(a.y(), b.y(), fraction, 1 - fraction, wave);
        }

        // Way two: up through the roof, then over everything.
        double topA = Math.max(a.y(), profile.heights[0]);
        double topB = Math.max(b.y(), profile.heights[profile.heights.length - 1]);
        double over = roof(terrain, a, topA, losses) + roof(terrain, b, topB, losses)
                + profile.hills(topA, topB, 0, 1, wave);
        boolean isOver = over < through;
        return new Path(Math.min(OPAQUE_DB, Math.min(through, over)),
                Math.max(1, (isOver ? topA : a.y()) - ground), Math.max(1, (isOver ? topB : b.y()) - ground));
    }

    private static double walls(Terrain terrain, Point from, Point to, double length, double[] losses) {
        double distance = from.distance(to);
        double loss = 0;
        double dx = (to.x() - from.x()) / distance;
        double dy = (to.y() - from.y()) / distance;
        double dz = (to.z() - from.z()) / distance;
        for (double at = 0.5; at < length && loss < OPAQUE_DB; at++) {
            loss += losses[material(terrain, from.x() + dx * at, from.y() + dy * at, from.z() + dz * at)];
        }
        return loss;
    }

    private static double roof(Terrain terrain, Point from, double top, double[] losses) {
        double loss = top > from.y() ? 6 : 0;  // the bend at the top
        for (double y = from.y(); y < top && loss < OPAQUE_DB; y++) {
            loss += losses[material(terrain, from.x(), y, from.z())];
        }
        return loss;
    }

    private static int material(Terrain terrain, double x, double y, double z) {
        return terrain.material((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z)).ordinal();
    }

    /** Ground heights along the way, at growing fractions of the distance. */
    private record Profile(double[] at, double[] heights, double length) {
        static Profile of(Terrain terrain, Point a, Point b, double length) {
            // Every block near the ends, where even a thin wall matters; wider steps in the middle.
            int blocks = (int) Math.max(2, length);
            int samples = blocks <= 2 * NEAR + MIDDLE ? blocks : 2 * NEAR + MIDDLE;
            double[] at = new double[samples + 1];
            double[] heights = new double[samples + 1];
            for (int i = 0; i <= samples; i++) {
                if (samples == blocks) {
                    at[i] = (double) i / samples;
                } else if (i <= NEAR) {
                    at[i] = i / length;
                } else if (i >= samples - NEAR) {
                    at[i] = 1 - (samples - i) / length;
                } else {
                    at[i] = (NEAR + (length - 2 * NEAR) * (i - NEAR) / MIDDLE) / length;
                }
                heights[i] = terrain.surface((int) Math.floor(a.x() + (b.x() - a.x()) * at[i]),
                        (int) Math.floor(a.z() + (b.z() - a.z()) * at[i]));
            }
            return new Profile(at, heights, length);
        }

        double average() {
            double sum = 0;
            for (int i = 1; i < at.length; i++) {
                sum += (heights[i] + heights[i - 1]) / 2 * (at[i] - at[i - 1]);
            }
            return sum;
        }

        /** Bending over the worst hill and the worst one on each side of it (Deygout's method). */
        double hills(double fromHeight, double toHeight, double from, double to, double wave) {
            if (length < 2) {
                return 0;
            }
            int first = 0;
            int last = at.length - 1;
            while (first < last && at[first] <= from) {
                first++;
            }
            while (last > first && at[last] >= to) {
                last--;
            }
            int main = worst(0, fromHeight, 1, toHeight, first, last, wave);
            if (main < 0) {
                return 0;
            }
            double loss = bend(0, fromHeight, 1, toHeight, main, wave);
            int before = worst(0, fromHeight, at[main], heights[main], first, main - 1, wave);
            int after = worst(at[main], heights[main], 1, toHeight, main + 1, last, wave);
            if (before >= 0) {
                loss += bend(0, fromHeight, at[main], heights[main], before, wave);
            }
            if (after >= 0) {
                loss += bend(at[main], heights[main], 1, toHeight, after, wave);
            }
            return loss;
        }

        private int worst(double t1, double h1, double t2, double h2, int first, int last, double wave) {
            int worst = -1;
            double most = 0;
            for (int i = first; i <= last; i++) {
                double v = obstruction(t1, h1, t2, h2, i, wave);
                if (v > most) {
                    most = v;
                    worst = i;
                }
            }
            return worst;
        }

        /** Fresnel's parameter: how deep the line of sight passes below the top, compared with the wave. */
        private double obstruction(double t1, double h1, double t2, double h2, int i, double wave) {
            double before = at[i] - t1;
            double after = t2 - at[i];
            double above = heights[i] - (h1 + (h2 - h1) * before / (t2 - t1));
            return above <= 0 || before <= 0 || after <= 0 ? 0
                    : above * Math.sqrt(2 * (t2 - t1) / (wave * length * before * after));
        }

        private double bend(double t1, double h1, double t2, double h2, int i, double wave) {
            double v = obstruction(t1, h1, t2, h2, i, wave) - 0.1;
            // Shifted to start at zero: the loss of merely touching the ground is already in the distance formula.
            return 0.9 + 20 * Math.log10(Math.sqrt(v * v + 1) + v);
        }
    }
}
