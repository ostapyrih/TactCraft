package tactcraft.emulator;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/** A processor as the machine sees it. Timing is counted in instructions, not clock cycles. */
public interface Cpu {
    int AX = 0, CX = 1, DX = 2, BX = 3, SP = 4, BP = 5, SI = 6, DI = 7;
    int ES = 0, CS = 1, SS = 2, DS = 3, FS = 4, GS = 5;

    void reset();

    /** Runs until the budget is spent or the CPU halts with no interrupt to wake it. @return instructions executed */
    int run(int maxInstructions);

    /** True after HLT until an interrupt arrives. A halted machine costs no host time. */
    boolean isHalted();

    /** The processor gave up after a third fault in a row. Only a reset helps. */
    default boolean isShutDown() { return false; }

    /** Level of the INTR pin; the interrupt controller lowers it once acknowledged. */
    void setInterruptLine(boolean high);

    /** Instructions executed so far in the current {@link #run} call. Devices use it to tell the time. */
    int executedInRun();

    /** Makes {@link #run} return after the current instruction. For devices, during a port access. */
    void stop();

    void raiseNmi();

    int getReg(int index);

    int getSeg(int index);

    int getIp();

    void setReg(int index, int value);

    /** As a real mode program would. */
    void setSeg(int index, int value);

    void setIp(int value);

    int getFlags();

    void setFlags(int value);

    void save(DataOutput out) throws IOException;

    void load(DataInput in) throws IOException;
}
