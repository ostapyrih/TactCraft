package tactcraft.emulator;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/** Interrupt controller: an 8259A with fixed priorities. An XT has one, an AT two. */
final class Pic8259 {
    private int requested, inService, masked = 0xFF, vectorBase;
    private int initStep;      // next ICW expected on the data port, 0 when initialised
    private boolean needsIcw4, single;
    private boolean readInService;

    void request(int irq) {
        requested |= 1 << irq;
    }

    /** The line fell before the CPU answered. */
    void cancel(int irq) {
        requested &= ~(1 << irq);
    }

    /** Whether an unmasked request outranks everything being serviced. */
    boolean isInterrupting() {
        int candidates = requested & ~masked;
        return candidates != 0
                && (inService == 0 || Integer.numberOfTrailingZeros(candidates) < Integer.numberOfTrailingZeros(inService));
    }

    /** Whether the vector is that of the line which leads to the second controller. */
    boolean isCascade(int vector) { return vector == vectorBase + 2; }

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

    void save(DataOutput out) throws IOException {
        out.writeByte(requested);
        out.writeByte(inService);
        out.writeByte(masked);
        out.writeByte(vectorBase);
        out.writeByte(initStep);
        out.writeBoolean(needsIcw4);
        out.writeBoolean(single);
        out.writeBoolean(readInService);
    }

    void load(DataInput in) throws IOException {
        requested = in.readUnsignedByte();
        inService = in.readUnsignedByte();
        masked = in.readUnsignedByte();
        vectorBase = in.readUnsignedByte();
        initStep = in.readUnsignedByte();
        needsIcw4 = in.readBoolean();
        single = in.readBoolean();
        readInService = in.readBoolean();
    }

    int readCommand() { return readInService ? inService : requested; }

    int readData() { return masked; }

    void writeCommand(int value) {
        if ((value & 0x10) != 0) {          // ICW1
            requested = inService = masked = 0;
            readInService = false;
            needsIcw4 = (value & 1) != 0;
            single = (value & 2) != 0;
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
            initStep = !single ? 3 : needsIcw4 ? 4 : 0;
        } else if (initStep == 3) {   // how the two are wired
            initStep = needsIcw4 ? 4 : 0;
        } else if (initStep == 4) {
            initStep = 0;
        } else {
            masked = value;
        }
    }
}
