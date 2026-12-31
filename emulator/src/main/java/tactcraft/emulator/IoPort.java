package tactcraft.emulator;

/** Where a port can sit on the bus: the jumper settings that the BIOS and DOS programs know. */
public enum IoPort {
    COM1(0x3F8, 8, 4), COM2(0x2F8, 8, 3),
    /** Share their interrupts with COM1 and COM2, as on real computers. */
    COM3(0x3E8, 8, 4), COM4(0x2E8, 8, 3),
    /** The printer port on the MDA card. The BIOS lists it first when it is there. */
    LPT_MONO(0x3BC, 3, 7),
    LPT_FIRST(0x378, 3, 7), LPT_SECOND(0x278, 3, 5),
    /** Network cards. */
    NET_FIRST(0x300, 32, 5), NET_SECOND(0x340, 32, 2),
    /** The same places, for a card with sixteen data lines. */
    NET_FIRST_16(0x300, 32, 5), NET_SECOND_16(0x340, 32, 2),
    /** The reader for memory cards. It pulls no interrupt. */
    CARD_READER(0x3E0, 8, 5),
    /** Two cards with four serial ports each. All of them pull one interrupt line. */
    COM5(0x100, 8, 7), COM6(0x108, 8, 7), COM7(0x110, 8, 7), COM8(0x118, 8, 7),
    COM9(0x120, 8, 7), COM10(0x128, 8, 7), COM11(0x130, 8, 7), COM12(0x138, 8, 7),
    /** The streamer of a server. It pulls no interrupt. */
    TAPE(0x230, 8, 5),
    /** A sound card. Its jumper chooses the interrupt line. */
    SOUND_IRQ7(0x220, 16, 7), SOUND_IRQ5(0x220, 16, 5), SOUND_IRQ3(0x220, 16, 3), SOUND_IRQ2(0x220, 16, 2);

    /** All serial ports, COM1 first. */
    public static final java.util.List<IoPort> SERIAL = java.util.List.of(COM1, COM2, COM3, COM4,
            COM5, COM6, COM7, COM8, COM9, COM10, COM11, COM12);

    final int base, size, irq;

    IoPort(int base, int size, int irq) {
        this.base = base;
        this.size = size;
        this.irq = irq;
    }

    public boolean isNetwork() { return this == NET_FIRST || this == NET_SECOND || isWide(); }

    boolean isWide() { return this == NET_FIRST_16 || this == NET_SECOND_16; }

    /** The settings of the jumper on a sound card; the first one is how it is sold. */
    public static final java.util.List<IoPort> SOUND = java.util.List.of(SOUND_IRQ7, SOUND_IRQ5, SOUND_IRQ3, SOUND_IRQ2);

    public int irq() { return irq; }

    public boolean isSerial() { return SERIAL.contains(this); }
}
