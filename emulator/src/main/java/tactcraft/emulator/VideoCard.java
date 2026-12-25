package tactcraft.emulator;

/** The display adapters. Each needs its own kind of monitor. */
public enum VideoCard {
    /** Monochrome Display Adapter: crisp text, no graphics. */
    MDA(0xB0000, 0x1000, 0x3B4),
    /** Color Graphics Adapter: 16 text colours and coarse graphics. */
    CGA(0xB8000, 0x4000, 0x3D4),
    /** Enhanced Graphics Adapter: 16 of 64 colours at 640x350. */
    EGA(0xB8000, 0x8000, 0x3D4),
    /** Video Graphics Array: 640x480, or 256 colours at 320x200. */
    VGA(0xB8000, 0x8000, 0x3D4);

    final int memory;
    final int memorySize;
    /** Port of the CRT controller; the mode register is 4 above and the status register 6 above. */
    final int ports;

    /** Whether the memory is in planes behind a window, and the registers say what the picture is. */
    boolean hasPlanes() { return this == EGA || this == VGA; }

    VideoCard(int memory, int memorySize, int ports) {
        this.memory = memory;
        this.memorySize = memorySize;
        this.ports = ports;
    }
}
