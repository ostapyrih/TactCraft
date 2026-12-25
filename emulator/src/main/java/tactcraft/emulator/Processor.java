package tactcraft.emulator;

/** The processors of the three generations of computers. */
public enum Processor {
    I8086(640), I80286(16 * 1024), I80386(16 * 1024);

    /** What the boards can take. */
    public final int maxRamKib;

    Processor(int maxRamKib) { this.maxRamKib = maxRamKib; }

    /** Everything after the XT: a second interrupt controller, extended memory, a keyboard that listens. */
    public boolean isAt() { return this != I8086; }
}
