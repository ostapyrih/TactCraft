package tactcraft.emulator;

/** The display adapters of the XT era. Each needs its own kind of monitor. */
public enum VideoCard {
    /** Monochrome Display Adapter: crisp text, no graphics. */
    MDA(0xB0000, 0x1000, 0x3B4),
    /** Color Graphics Adapter: 16 text colours and coarse graphics. */
    CGA(0xB8000, 0x4000, 0x3D4);

    final int memory;
    final int memorySize;
    /** Port of the CRT controller; the mode register is 4 above and the status register 6 above. */
    final int ports;

    VideoCard(int memory, int memorySize, int ports) {
        this.memory = memory;
        this.memorySize = memorySize;
        this.ports = ports;
    }
}
