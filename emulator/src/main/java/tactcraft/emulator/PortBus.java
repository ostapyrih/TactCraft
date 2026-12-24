package tactcraft.emulator;

/** The I/O port space as seen by the CPU. Values are unsigned. */
public interface PortBus {
    /** Nothing attached: reads float high, writes are lost. */
    PortBus EMPTY = new PortBus() {
        @Override public int in8(int port) { return 0xFF; }
        @Override public void out8(int port, int value) { }
    };

    int in8(int port);

    void out8(int port, int value);

    default int in16(int port) {
        return in8(port) | in8((port + 1) & 0xFFFF) << 8;
    }

    default void out16(int port, int value) {
        out8(port, value & 0xFF);
        out8((port + 1) & 0xFFFF, value >> 8);
    }
}
