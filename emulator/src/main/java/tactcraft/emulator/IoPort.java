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
    CARD_READER(0x3E0, 8, 5);

    final int base, size, irq;

    IoPort(int base, int size, int irq) {
        this.base = base;
        this.size = size;
        this.irq = irq;
    }

    public boolean isNetwork() { return this == NET_FIRST || this == NET_SECOND || isWide(); }

    boolean isWide() { return this == NET_FIRST_16 || this == NET_SECOND_16; }

    public boolean isSerial() { return ordinal() <= COM4.ordinal(); }
}
