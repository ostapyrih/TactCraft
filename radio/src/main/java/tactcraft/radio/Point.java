package tactcraft.radio;

/** A place in the world, in blocks. North is towards negative z, as in the game. */
public record Point(double x, double y, double z) {
    double horizontalDistance(Point other) { return Math.hypot(other.x - x, other.z - z); }

    double distance(Point other) {
        double horizontal = horizontalDistance(other);
        return Math.hypot(horizontal, other.y - y);
    }

    /** Compass bearing in degrees: 0 is north, 90 is east. */
    public double bearingTo(Point other) { return Math.toDegrees(Math.atan2(other.x - x, z - other.z)); }
}
