package tactcraft.emulator;

/** Interrupt controller: a single 8259A with fixed priorities, as in the IBM PC and XT. */
final class Pic8259 {
    private int requested, inService, masked = 0xFF, vectorBase;
    private int initStep;      // next ICW expected on the data port, 0 when initialised
    private boolean needsIcw4;
    private boolean readInService;

    void request(int irq) {
        requested |= 1 << irq;
    }

    /** Whether an unmasked request outranks everything being serviced. */
    boolean isInterrupting() {
        int candidates = requested & ~masked;
        return candidates != 0
                && (inService == 0 || Integer.numberOfTrailingZeros(candidates) < Integer.numberOfTrailingZeros(inService));
    }

    int acknowledge() {
        int candidates = requested & ~masked;
        if (candidates == 0) {
            return vectorBase + 7;  // spurious
        }
        int bit = Integer.lowestOneBit(candidates);
        requested &= ~bit;
        inService |= bit;
        return vectorBase + Integer.numberOfTrailingZeros(bit);
    }

    int readCommand() { return readInService ? inService : requested; }

    int readData() { return masked; }

    void writeCommand(int value) {
        if ((value & 0x10) != 0) {          // ICW1
            requested = inService = masked = 0;
            readInService = false;
            needsIcw4 = (value & 1) != 0;
            initStep = 2;
        } else if ((value & 0x08) != 0) {   // OCW3
            if ((value & 2) != 0) {
                readInService = (value & 1) != 0;
            }
        } else if ((value & 0x20) != 0) {   // end of interrupt
            inService &= (value & 0x40) != 0 ? ~(1 << (value & 7)) : inService - 1;
        }
    }

    void writeData(int value) {
        if (initStep == 2) {
            vectorBase = value & 0xF8;
            initStep = needsIcw4 ? 4 : 0;
        } else if (initStep == 4) {
            initStep = 0;
        } else {
            masked = value;
        }
    }
}
