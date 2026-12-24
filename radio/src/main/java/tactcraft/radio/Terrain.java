package tactcraft.radio;

/** The world as radio waves see it. Called only from the thread that owns the {@link Ether}. */
public interface Terrain {
    /** Height of the top of the highest obstacle in this column. */
    double surface(int x, int z);

    /** What fills this block. Asked only near antennas; blocks that are not known should be reported as air. */
    Material material(int x, int y, int z);
}
