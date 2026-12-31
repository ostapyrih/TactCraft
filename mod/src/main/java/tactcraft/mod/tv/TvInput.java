package tactcraft.mod.tv;

import net.minecraft.world.phys.Vec3;

/** A socket at the back of a television, and how long its cable may be in blocks. */
public enum TvInput {
    ANTENNA(32), RCA(8), SCART(3);

    private final int reach;

    TvInput(int reach) { this.reach = reach; }

    public int reach() { return reach; }

    /** The yellow one of the three plugs, in pixels of a television that faces north. */
    public static final Vec3 VIDEO_SOCKET = new Vec3(8, 3, 15);
    /** The white and the red one. */
    public static final Vec3 LEFT_SOCKET = new Vec3(9.2, 3, 15), RIGHT_SOCKET = new Vec3(10.4, 3, 15);
}
