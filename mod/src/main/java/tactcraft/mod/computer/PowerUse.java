package tactcraft.mod.computer;

/**
 * What a part takes from the power supply, W.
 *
 * @param idle switched on, but with nothing to do
 * @param busy working as hard as it can
 * @param start while its motor speeds up after switching on
 */
public record PowerUse(double idle, double busy, double start) {
    public static PowerUse constant(double watts) { return new PowerUse(watts, watts, watts); }

    public static PowerUse between(double idle, double busy) { return new PowerUse(idle, busy, busy); }

    /** The most it can ever take. The power supply must be able to give this. */
    public double peak() { return Math.max(busy, start); }

    /** @param work 0 when idle, 1 when busy */
    public double at(double work) { return idle + (busy - idle) * work; }
}
