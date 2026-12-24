package tactcraft.radio;

/** The place of one or more antennas. Belongs to one {@link Ether}. */
public final class Site {
    final int id;
    private Point position;
    /** Changes whenever remembered paths from here become wrong. */
    int version;

    Site(int id, Point position) {
        this.id = id;
        this.position = position;
    }

    public Point position() { return position; }

    /** Moves the antenna. Less than half a block is ignored, so that standing people cost nothing. */
    public void moveTo(Point target) {
        if (position.distance(target) >= 0.5) {
            position = target;
            version++;
        }
    }
}
