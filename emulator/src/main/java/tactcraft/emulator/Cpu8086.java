package tactcraft.emulator;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.function.IntSupplier;

/**
 * Instruction-level Intel 8086/8088. Timing is counted in instructions, not clock cycles.
 *
 * <p>Follows the 8086 where it differs from later x86: PUSH SP stores the decremented value,
 * shift counts are not masked, 16-bit accesses wrap inside the segment, opcodes 60-6F alias
 * 70-7F, and a divide error returns to the instruction after the division.
 *
 * <p>Not thread-safe: one thread at a time may use an instance.
 */
public final class Cpu8086 {
    public static final int AX = 0, CX = 1, DX = 2, BX = 3, SP = 4, BP = 5, SI = 6, DI = 7;
    public static final int ES = 0, CS = 1, SS = 2, DS = 3;

    public static final int CF = 0x001, PF = 0x004, AF = 0x010, ZF = 0x040, SF = 0x080,
            TF = 0x100, IF = 0x200, DF = 0x400, OF = 0x800;
    /** Bits that always read as one on an 8086. */
    private static final int FIXED_FLAGS = 0xF002;

    private final Memory mem;
    private final PortBus ports;
    private final IntSupplier acknowledge;

    private final int[] regs = new int[8];
    private final int[] segs = new int[4];
    private int ip;

    // ZF, SF and PF are derived on demand: most results are never tested.
    private int zeroSource;    // ZF is set when this is 0
    private int signSource;    // SF is set when this is negative
    private int paritySource;  // PF is set when the low byte has an even number of ones
    private boolean carry, adjust, overflow, trap, interruptsOn, down;

    private boolean halted;
    private boolean interruptLine;
    private boolean nmi;
    private boolean inhibitInterrupts;

    private int budget;
    private int executed;

    // Decode state of the current instruction.
    private int instructionStart;
    private int segmentOverride;
    private int repeat;  // 0, 0xF2 or 0xF3
    private int mod, reg, rm;
    private int eaBase, eaOffset;

    /**
     * @param acknowledge called when a hardware interrupt is accepted; returns its vector number
     */
    public Cpu8086(Memory mem, PortBus ports, IntSupplier acknowledge) {
        this.mem = mem;
        this.ports = ports;
        this.acknowledge = acknowledge;
        reset();
    }

    public void reset() {
        java.util.Arrays.fill(regs, 0);
        java.util.Arrays.fill(segs, 0);
        segs[CS] = 0xFFFF;
        ip = 0;
        setFlags(0);
        halted = false;
        nmi = false;
        inhibitInterrupts = false;
    }

    // ---- Host interface ----

    public int getReg(int index) { return regs[index]; }

    public void setReg(int index, int value) { regs[index] = value & 0xFFFF; }

    public int getSeg(int index) { return segs[index]; }

    public void setSeg(int index, int value) { segs[index] = value & 0xFFFF; }

    public int getIp() { return ip; }

    public void setIp(int value) { ip = value & 0xFFFF; }

    /** True after HLT until an interrupt arrives. A halted machine costs no host time. */
    public boolean isHalted() { return halted; }

    /** Level of the INTR pin; the interrupt controller lowers it once acknowledged. */
    public void setInterruptLine(boolean high) { interruptLine = high; }

    /** Instructions executed so far in the current {@link #run} call. Devices use it to tell the time. */
    public int executedInRun() { return executed; }

    /** Makes {@link #run} return after the current instruction. For devices, during a port access. */
    public void stop() { budget = executed; }

    public void raiseNmi() { nmi = true; }

    public int getFlags() {
        return FIXED_FLAGS
                | (carry ? CF : 0)
                | (parity() ? PF : 0)
                | (adjust ? AF : 0)
                | (zeroSource == 0 ? ZF : 0)
                | (signSource < 0 ? SF : 0)
                | (trap ? TF : 0)
                | (interruptsOn ? IF : 0)
                | (down ? DF : 0)
                | (overflow ? OF : 0);
    }

    public void setFlags(int f) {
        setLowFlags(f);
        trap = (f & TF) != 0;
        interruptsOn = (f & IF) != 0;
        down = (f & DF) != 0;
        overflow = (f & OF) != 0;
    }

    private void setLowFlags(int f) {
        carry = (f & CF) != 0;
        paritySource = (f & PF) != 0 ? 0 : 1;
        adjust = (f & AF) != 0;
        zeroSource = (f & ZF) != 0 ? 0 : 1;
        signSource = (f & SF) != 0 ? -1 : 0;
    }

    /**
     * Runs until the budget is spent or the CPU halts with no interrupt to wake it.
     * Each iteration of a repeated string instruction counts as one instruction.
     *
     * @return the number of instructions executed
     */
    public int run(int maxInstructions) {
        budget = maxInstructions;
        executed = 0;
        while (executed < budget) {
            if (inhibitInterrupts) {
                inhibitInterrupts = false;
            } else if (interruptPending()) {
                acceptInterrupt();
            }
            if (halted) {
                break;
            }
            boolean singleStep = trap;
            executed++;
            step();
            if (singleStep) {
                interrupt(1);
            }
        }
        int result = executed;
        executed = 0;
        return result;
    }

    private boolean interruptPending() {
        return nmi || (interruptLine && interruptsOn);
    }

    private void acceptInterrupt() {
        halted = false;
        if (nmi) {
            nmi = false;
            interrupt(2);
        } else {
            interrupt(acknowledge.getAsInt() & 0xFF);
        }
    }

    private void interrupt(int vector) {
        push(getFlags());
        push(segs[CS]);
        push(ip);
        interruptsOn = false;
        trap = false;
        ip = read16(0, vector * 4);
        segs[CS] = read16(0, vector * 4 + 2);
    }

    void save(DataOutput out) throws IOException {
        for (int value : regs) {
            out.writeShort(value);
        }
        for (int value : segs) {
            out.writeShort(value);
        }
        out.writeShort(ip);
        out.writeShort(getFlags());
        out.writeBoolean(halted);
        out.writeBoolean(nmi);
        out.writeBoolean(inhibitInterrupts);
    }

    void load(DataInput in) throws IOException {
        for (int i = 0; i < regs.length; i++) {
            regs[i] = in.readUnsignedShort();
        }
        for (int i = 0; i < segs.length; i++) {
            segs[i] = in.readUnsignedShort();
        }
        ip = in.readUnsignedShort();
        setFlags(in.readUnsignedShort());
        halted = in.readBoolean();
        nmi = in.readBoolean();
        inhibitInterrupts = in.readBoolean();
    }

    // ---- Memory and registers ----

    private int read16(int base, int offset) {
        return mem.read8(base + offset) | mem.read8(base + ((offset + 1) & 0xFFFF)) << 8;
    }

    private void write16(int base, int offset, int value) {
        mem.write8(base + offset, value);
        mem.write8(base + ((offset + 1) & 0xFFFF), value >> 8);
    }

    private int fetch8() {
        int value = mem.read8((segs[CS] << 4) + ip);
        ip = (ip + 1) & 0xFFFF;
        return value;
    }

    private int fetch16() {
        int low = fetch8();
        return low | fetch8() << 8;
    }

    private void push(int value) {
        int sp = (regs[SP] - 2) & 0xFFFF;
        regs[SP] = sp;
        write16(segs[SS] << 4, sp, value);
    }

    private int pop() {
        int sp = regs[SP];
        regs[SP] = (sp + 2) & 0xFFFF;
        return read16(segs[SS] << 4, sp);
    }

    private int getReg8(int r) {
        return r < 4 ? regs[r] & 0xFF : regs[r - 4] >> 8;
    }

    private void setReg8(int r, int value) {
        value &= 0xFF;
        if (r < 4) {
            regs[r] = (regs[r] & 0xFF00) | value;
        } else {
            regs[r - 4] = (regs[r - 4] & 0xFF) | value << 8;
        }
    }

    /** Base address of the default segment, or of the override prefix when there is one. */
    private int dataBase(int defaultSegment) {
        return segs[segmentOverride >= 0 ? segmentOverride : defaultSegment] << 4;
    }

    private void decodeModRm() {
        int b = fetch8();
        mod = b >> 6;
        reg = (b >> 3) & 7;
        rm = b & 7;
        if (mod == 3) {
            return;
        }
        int offset;
        int segment = DS;
        switch (rm) {
            case 0 -> offset = regs[BX] + regs[SI];
            case 1 -> offset = regs[BX] + regs[DI];
            case 2 -> { offset = regs[BP] + regs[SI]; segment = SS; }
            case 3 -> { offset = regs[BP] + regs[DI]; segment = SS; }
            case 4 -> offset = regs[SI];
            case 5 -> offset = regs[DI];
            case 6 -> {
                if (mod == 0) {
                    offset = fetch16();
                } else {
                    offset = regs[BP];
                    segment = SS;
                }
            }
            default -> offset = regs[BX];
        }
        if (mod == 1) {
            offset += (byte) fetch8();
        } else if (mod == 2) {
            offset += fetch16();
        }
        eaOffset = offset & 0xFFFF;
        eaBase = dataBase(segment);
    }

    private int readRm8() {
        return mod == 3 ? getReg8(rm) : mem.read8(eaBase + eaOffset);
    }

    private void writeRm8(int value) {
        if (mod == 3) {
            setReg8(rm, value);
        } else {
            mem.write8(eaBase + eaOffset, value);
        }
    }

    private int readRm16() {
        return mod == 3 ? regs[rm] : read16(eaBase, eaOffset);
    }

    private void writeRm16(int value) {
        if (mod == 3) {
            regs[rm] = value & 0xFFFF;
        } else {
            write16(eaBase, eaOffset, value);
        }
    }

    // ---- Flags and arithmetic ----

    private boolean parity() {
        return (Integer.bitCount(paritySource & 0xFF) & 1) == 0;
    }

    private void setResult8(int r) {
        zeroSource = r & 0xFF;
        signSource = (byte) r;
        paritySource = r;
    }

    private void setResult16(int r) {
        zeroSource = r & 0xFFFF;
        signSource = (short) r;
        paritySource = r;
    }

    private void setResult(int r, boolean word) {
        if (word) {
            setResult16(r);
        } else {
            setResult8(r);
        }
    }

    private int add(int a, int b, int carryIn, boolean word) {
        int r = a + b + carryIn;
        carry = (r & (word ? 0x10000 : 0x100)) != 0;
        adjust = ((a ^ b ^ r) & 0x10) != 0;
        overflow = ((a ^ r) & (b ^ r) & (word ? 0x8000 : 0x80)) != 0;
        setResult(r, word);
        return r & (word ? 0xFFFF : 0xFF);
    }

    private int subtract(int a, int b, int borrow, boolean word) {
        int r = a - b - borrow;
        carry = r < 0;
        adjust = ((a ^ b ^ r) & 0x10) != 0;
        overflow = ((a ^ b) & (a ^ r) & (word ? 0x8000 : 0x80)) != 0;
        setResult(r, word);
        return r & (word ? 0xFFFF : 0xFF);
    }

    private int logic(int r, boolean word) {
        carry = false;
        adjust = false;
        overflow = false;
        setResult(r, word);
        return r;
    }

    /** Operations in the order used by opcodes 00-3F and the 80-83 group; 7 is CMP. */
    private int alu(int operation, int a, int b, boolean word) {
        return switch (operation) {
            case 0 -> add(a, b, 0, word);
            case 1 -> logic(a | b, word);
            case 2 -> add(a, b, carry ? 1 : 0, word);
            case 3 -> subtract(a, b, carry ? 1 : 0, word);
            case 4 -> logic(a & b, word);
            case 6 -> logic(a ^ b, word);
            default -> subtract(a, b, 0, word);
        };
    }

    private int increment(int a, boolean word) {
        boolean savedCarry = carry;
        int r = add(a, 1, 0, word);
        carry = savedCarry;
        return r;
    }

    private int decrement(int a, boolean word) {
        boolean savedCarry = carry;
        int r = subtract(a, 1, 0, word);
        carry = savedCarry;
        return r;
    }

    private int shift(int operation, int value, int count, boolean word) {
        if (count == 0) {
            return value;
        }
        int width = word ? 16 : 8;
        int top = 1 << (width - 1);
        int mask = (top << 1) - 1;
        // Shorten long counts to an equivalent one; the 8086 really does loop up to 255 times.
        if (operation < 2) {
            count = (count - 1) % width + 1;
        } else if (operation < 4) {
            count = (count - 1) % (width + 1) + 1;
        } else {
            count = Math.min(count, width + 1);
        }
        int v = value;
        int before = v;
        while (count-- > 0) {
            before = v;
            switch (operation) {
                case 0 -> {
                    carry = (v & top) != 0;
                    v = (v << 1 | (carry ? 1 : 0)) & mask;
                }
                case 1 -> {
                    carry = (v & 1) != 0;
                    v = v >> 1 | (carry ? top : 0);
                }
                case 2 -> {
                    boolean out = (v & top) != 0;
                    v = (v << 1 | (carry ? 1 : 0)) & mask;
                    carry = out;
                }
                case 3 -> {
                    boolean out = (v & 1) != 0;
                    v = v >> 1 | (carry ? top : 0);
                    carry = out;
                }
                case 5 -> {
                    carry = (v & 1) != 0;
                    v >>= 1;
                }
                case 7 -> {
                    carry = (v & 1) != 0;
                    v = v >> 1 | (v & top);
                }
                default -> {
                    carry = (v & top) != 0;
                    v = (v << 1) & mask;
                }
            }
        }
        overflow = ((before ^ v) & top) != 0;
        if (operation >= 4) {
            adjust = false;
            setResult(v, word);
        }
        return v;
    }

    // ---- Execution ----

    private void step() {
        instructionStart = ip;
        segmentOverride = -1;
        repeat = 0;
        while (true) {
            int op = fetch8();
            switch (op) {
                case 0x26, 0x2E, 0x36, 0x3E -> segmentOverride = (op >> 3) & 3;
                case 0xF0, 0xF1 -> { }  // LOCK: there is only one bus master
                case 0xF2, 0xF3 -> repeat = op;
                default -> {
                    execute(op);
                    return;
                }
            }
            if (ip == instructionStart) {
                return;  // a whole segment of prefixes: give the host its thread back
            }
        }
    }

    // HotSpot refuses to compile methods over 8000 bytes of bytecode, so keep this a dispatcher.
    private void execute(int op) {
        if (op < 0x40) {
            executeLow(op);
            return;
        }
        switch (op >> 3) {
            case 0x08 -> regs[op & 7] = increment(regs[op & 7], true);
            case 0x09 -> regs[op & 7] = decrement(regs[op & 7], true);
            case 0x0A -> pushRegister(op & 7);
            case 0x0B -> {
                int value = pop();
                regs[op & 7] = value;
            }
            case 0x0C, 0x0D, 0x0E, 0x0F -> {
                int target = (byte) fetch8();
                if (condition(op & 15)) {
                    ip = (ip + target) & 0xFFFF;
                }
            }
            case 0x10, 0x11 -> executeMoves(op);
            case 0x12 -> {
                int value = regs[AX];
                regs[AX] = regs[op & 7];
                regs[op & 7] = value;
            }
            case 0x13 -> executeMisc98(op);
            case 0x14, 0x15 -> executeAccumulator(op);
            case 0x16 -> setReg8(op & 7, fetch8());
            case 0x17 -> regs[op & 7] = fetch16();
            case 0x18, 0x19 -> executeReturns(op);
            case 0x1A, 0x1B -> executeShiftsAndAdjust(op);
            case 0x1C, 0x1D -> executeLoopsAndPorts(op);
            default -> executeGroups(op);
        }
    }

    private void executeLow(int op) {
        int operation = op >> 3;
        boolean word = (op & 1) != 0;
        switch (op & 7) {
            case 0 -> {
                decodeModRm();
                int r = alu(operation, readRm8(), getReg8(reg), false);
                if (operation != 7) {
                    writeRm8(r);
                }
            }
            case 1 -> {
                decodeModRm();
                int r = alu(operation, readRm16(), regs[reg], true);
                if (operation != 7) {
                    writeRm16(r);
                }
            }
            case 2 -> {
                decodeModRm();
                int r = alu(operation, getReg8(reg), readRm8(), false);
                if (operation != 7) {
                    setReg8(reg, r);
                }
            }
            case 3 -> {
                decodeModRm();
                int r = alu(operation, regs[reg], readRm16(), true);
                if (operation != 7) {
                    regs[reg] = r;
                }
            }
            case 4, 5 -> {
                int r = alu(operation, word ? regs[AX] : regs[AX] & 0xFF, word ? fetch16() : fetch8(), word);
                if (operation == 7) {
                    return;
                }
                if (word) {
                    regs[AX] = r;
                } else {
                    setReg8(0, r);
                }
            }
            case 6 -> push(segs[operation & 3]);  // 26, 2E, 36 and 3E never get here
            default -> {
                switch (op) {
                    case 0x27 -> decimalAdjust(false);
                    case 0x2F -> decimalAdjust(true);
                    case 0x37 -> asciiAdjust(false);
                    case 0x3F -> asciiAdjust(true);
                    default -> loadSegment(operation & 3, pop());
                }
            }
        }
    }

    private void loadSegment(int segment, int value) {
        segs[segment] = value;
        inhibitInterrupts = true;  // lets software load SS and SP as a pair
    }

    private void pushRegister(int r) {
        push(r == SP ? regs[SP] - 2 : regs[r]);
    }

    private boolean condition(int code) {
        boolean result = switch (code >> 1) {
            case 0 -> overflow;
            case 1 -> carry;
            case 2 -> zeroSource == 0;
            case 3 -> carry || zeroSource == 0;
            case 4 -> signSource < 0;
            case 5 -> parity();
            case 6 -> (signSource < 0) != overflow;
            default -> zeroSource == 0 || (signSource < 0) != overflow;
        };
        return result == ((code & 1) == 0);
    }

    private void executeMoves(int op) {
        decodeModRm();
        switch (op) {
            case 0x80, 0x82 -> {
                int a = readRm8();
                int r = alu(reg, a, fetch8(), false);
                if (reg != 7) {
                    writeRm8(r);
                }
            }
            case 0x81, 0x83 -> {
                int a = readRm16();
                int b = op == 0x81 ? fetch16() : (byte) fetch8() & 0xFFFF;
                int r = alu(reg, a, b, true);
                if (reg != 7) {
                    writeRm16(r);
                }
            }
            case 0x84 -> logic(readRm8() & getReg8(reg), false);
            case 0x85 -> logic(readRm16() & regs[reg], true);
            case 0x86 -> {
                int value = readRm8();
                writeRm8(getReg8(reg));
                setReg8(reg, value);
            }
            case 0x87 -> {
                int value = readRm16();
                writeRm16(regs[reg]);
                regs[reg] = value;
            }
            case 0x88 -> writeRm8(getReg8(reg));
            case 0x89 -> writeRm16(regs[reg]);
            case 0x8A -> setReg8(reg, readRm8());
            case 0x8B -> regs[reg] = readRm16();
            case 0x8C -> writeRm16(segs[reg & 3]);
            case 0x8D -> regs[reg] = eaOffset;
            case 0x8E -> loadSegment(reg & 3, readRm16());
            default -> writeRm16(pop());
        }
    }

    private void executeMisc98(int op) {
        switch (op) {
            case 0x98 -> regs[AX] = (byte) regs[AX] & 0xFFFF;
            case 0x99 -> regs[DX] = (regs[AX] & 0x8000) != 0 ? 0xFFFF : 0;
            case 0x9A -> {
                int offset = fetch16();
                int segment = fetch16();
                push(segs[CS]);
                push(ip);
                segs[CS] = segment;
                ip = offset;
            }
            case 0x9B -> { }  // WAIT: no coprocessor to wait for
            case 0x9C -> push(getFlags());
            case 0x9D -> setFlags(pop());
            case 0x9E -> setLowFlags(regs[AX] >> 8);
            default -> setReg8(4, getFlags());
        }
    }

    private void executeAccumulator(int op) {
        switch (op) {
            case 0xA0 -> {
                int offset = fetch16();
                setReg8(0, mem.read8(dataBase(DS) + offset));
            }
            case 0xA1 -> {
                int offset = fetch16();
                regs[AX] = read16(dataBase(DS), offset);
            }
            case 0xA2 -> {
                int offset = fetch16();
                mem.write8(dataBase(DS) + offset, regs[AX]);
            }
            case 0xA3 -> {
                int offset = fetch16();
                write16(dataBase(DS), offset, regs[AX]);
            }
            case 0xA8 -> logic(regs[AX] & 0xFF & fetch8(), false);
            case 0xA9 -> logic(regs[AX] & fetch16(), true);
            default -> executeString(op);
        }
    }

    private void executeString(int op) {
        if (repeat == 0) {
            stringIteration(op);
            return;
        }
        boolean compares = (op & 0xF6) == 0xA6;  // CMPS and SCAS
        while (regs[CX] != 0) {
            stringIteration(op);
            regs[CX] = (regs[CX] - 1) & 0xFFFF;
            if (regs[CX] == 0 || (compares && (zeroSource == 0) != (repeat == 0xF3))) {
                return;
            }
            if (executed >= budget || trap || interruptPending()) {
                ip = instructionStart;  // resume here, prefixes included
                return;
            }
            executed++;
        }
    }

    private void stringIteration(int op) {
        boolean word = (op & 1) != 0;
        int si = regs[SI];
        int di = regs[DI];
        int extra = segs[ES] << 4;
        int delta = (word ? 2 : 1) * (down ? -1 : 1);
        boolean usesSource = true;
        boolean usesDestination = true;
        switch (op) {
            case 0xA4 -> mem.write8(extra + di, mem.read8(dataBase(DS) + si));
            case 0xA5 -> write16(extra, di, read16(dataBase(DS), si));
            case 0xA6 -> subtract(mem.read8(dataBase(DS) + si), mem.read8(extra + di), 0, false);
            case 0xA7 -> subtract(read16(dataBase(DS), si), read16(extra, di), 0, true);
            case 0xAA, 0xAB -> {
                usesSource = false;
                if (word) {
                    write16(extra, di, regs[AX]);
                } else {
                    mem.write8(extra + di, regs[AX]);
                }
            }
            case 0xAC, 0xAD -> {
                usesDestination = false;
                if (word) {
                    regs[AX] = read16(dataBase(DS), si);
                } else {
                    setReg8(0, mem.read8(dataBase(DS) + si));
                }
            }
            default -> {
                usesSource = false;
                if (word) {
                    subtract(regs[AX], read16(extra, di), 0, true);
                } else {
                    subtract(regs[AX] & 0xFF, mem.read8(extra + di), 0, false);
                }
            }
        }
        if (usesSource) {
            regs[SI] = (si + delta) & 0xFFFF;
        }
        if (usesDestination) {
            regs[DI] = (di + delta) & 0xFFFF;
        }
    }

    private void executeReturns(int op) {
        switch (op) {
            case 0xC0, 0xC2 -> {
                int extra = fetch16();
                ip = pop();
                regs[SP] = (regs[SP] + extra) & 0xFFFF;
            }
            case 0xC1, 0xC3 -> ip = pop();
            case 0xC4, 0xC5 -> {
                decodeModRm();
                int offset = read16(eaBase, eaOffset);
                segs[op == 0xC4 ? ES : DS] = read16(eaBase, (eaOffset + 2) & 0xFFFF);
                regs[reg] = offset;
            }
            case 0xC6 -> {
                decodeModRm();
                writeRm8(fetch8());
            }
            case 0xC7 -> {
                decodeModRm();
                writeRm16(fetch16());
            }
            case 0xC8, 0xCA -> {
                int extra = fetch16();
                ip = pop();
                segs[CS] = pop();
                regs[SP] = (regs[SP] + extra) & 0xFFFF;
            }
            case 0xC9, 0xCB -> {
                ip = pop();
                segs[CS] = pop();
            }
            case 0xCC -> interrupt(3);
            case 0xCD -> interrupt(fetch8());
            case 0xCE -> {
                if (overflow) {
                    interrupt(4);
                }
            }
            default -> {
                ip = pop();
                segs[CS] = pop();
                setFlags(pop());
            }
        }
    }

    private void executeShiftsAndAdjust(int op) {
        switch (op) {
            case 0xD0, 0xD2 -> {
                decodeModRm();
                writeRm8(shift(reg, readRm8(), op == 0xD0 ? 1 : regs[CX] & 0xFF, false));
            }
            case 0xD1, 0xD3 -> {
                decodeModRm();
                writeRm16(shift(reg, readRm16(), op == 0xD1 ? 1 : regs[CX] & 0xFF, true));
            }
            case 0xD4 -> {
                int divisor = fetch8();
                if (divisor == 0) {
                    interrupt(0);
                    return;
                }
                int al = regs[AX] & 0xFF;
                regs[AX] = al / divisor << 8 | al % divisor;
                setResult8(regs[AX]);
            }
            case 0xD5 -> {
                int al = ((regs[AX] >> 8) * fetch8() + (regs[AX] & 0xFF)) & 0xFF;
                regs[AX] = al;
                setResult8(al);
            }
            case 0xD6 -> setReg8(0, carry ? 0xFF : 0);  // undocumented SALC
            case 0xD7 -> setReg8(0, mem.read8(dataBase(DS) + ((regs[BX] + (regs[AX] & 0xFF)) & 0xFFFF)));
            default -> decodeModRm();  // ESC: coprocessor instruction, no 8087 fitted
        }
    }

    private void executeLoopsAndPorts(int op) {
        switch (op) {
            case 0xE0, 0xE1, 0xE2, 0xE3 -> {
                int target = (byte) fetch8();
                if (op != 0xE3) {
                    regs[CX] = (regs[CX] - 1) & 0xFFFF;
                }
                boolean taken = switch (op) {
                    case 0xE0 -> regs[CX] != 0 && zeroSource != 0;
                    case 0xE1 -> regs[CX] != 0 && zeroSource == 0;
                    case 0xE2 -> regs[CX] != 0;
                    default -> regs[CX] == 0;
                };
                if (taken) {
                    ip = (ip + target) & 0xFFFF;
                }
            }
            case 0xE4 -> setReg8(0, ports.in8(fetch8()));
            case 0xE5 -> regs[AX] = ports.in16(fetch8()) & 0xFFFF;
            case 0xE6 -> ports.out8(fetch8(), regs[AX] & 0xFF);
            case 0xE7 -> ports.out16(fetch8(), regs[AX]);
            case 0xE8 -> {
                int target = fetch16();
                push(ip);
                ip = (ip + target) & 0xFFFF;
            }
            case 0xE9 -> {
                int target = fetch16();
                ip = (ip + target) & 0xFFFF;
            }
            case 0xEA -> {
                int offset = fetch16();
                segs[CS] = fetch16();
                ip = offset;
            }
            case 0xEB -> {
                int target = (byte) fetch8();
                ip = (ip + target) & 0xFFFF;
            }
            case 0xEC -> setReg8(0, ports.in8(regs[DX]));
            case 0xED -> regs[AX] = ports.in16(regs[DX]) & 0xFFFF;
            case 0xEE -> ports.out8(regs[DX], regs[AX] & 0xFF);
            default -> ports.out16(regs[DX], regs[AX]);
        }
    }

    private void executeGroups(int op) {
        switch (op) {
            case 0xF4 -> halted = true;
            case 0xF5 -> carry = !carry;
            case 0xF6 -> {
                decodeModRm();
                unaryGroup8();
            }
            case 0xF7 -> {
                decodeModRm();
                unaryGroup16();
            }
            case 0xF8 -> carry = false;
            case 0xF9 -> carry = true;
            case 0xFA -> interruptsOn = false;
            case 0xFB -> {
                inhibitInterrupts |= !interruptsOn;  // takes effect after the next instruction
                interruptsOn = true;
            }
            case 0xFC -> down = false;
            case 0xFD -> down = true;
            case 0xFE -> {
                decodeModRm();
                if (reg == 0) {
                    writeRm8(increment(readRm8(), false));
                } else if (reg == 1) {
                    writeRm8(decrement(readRm8(), false));
                }
            }
            default -> {
                decodeModRm();
                jumpGroup();
            }
        }
    }

    private void jumpGroup() {
        switch (reg) {
            case 0 -> writeRm16(increment(readRm16(), true));
            case 1 -> writeRm16(decrement(readRm16(), true));
            case 2 -> {
                int target = readRm16();
                push(ip);
                ip = target;
            }
            case 3 -> {
                int offset = read16(eaBase, eaOffset);
                int segment = read16(eaBase, (eaOffset + 2) & 0xFFFF);
                push(segs[CS]);
                push(ip);
                segs[CS] = segment;
                ip = offset;
            }
            case 4 -> ip = readRm16();
            case 5 -> {
                int offset = read16(eaBase, eaOffset);
                segs[CS] = read16(eaBase, (eaOffset + 2) & 0xFFFF);
                ip = offset;
            }
            default -> {
                if (mod == 3) {
                    pushRegister(rm);
                } else {
                    push(readRm16());
                }
            }
        }
    }

    private void unaryGroup8() {
        int value = readRm8();
        switch (reg) {
            case 0, 1 -> logic(value & fetch8(), false);
            case 2 -> writeRm8(~value);
            case 3 -> writeRm8(subtract(0, value, 0, false));
            case 4 -> {
                regs[AX] = (regs[AX] & 0xFF) * value;
                carry = overflow = regs[AX] > 0xFF;
            }
            case 5 -> {
                int product = (byte) regs[AX] * (byte) value;
                regs[AX] = product & 0xFFFF;
                carry = overflow = product != (byte) product;
            }
            case 6 -> {
                if (value == 0 || regs[AX] / value > 0xFF) {
                    interrupt(0);
                    return;
                }
                regs[AX] = regs[AX] % value << 8 | regs[AX] / value;
            }
            default -> {
                int dividend = (short) regs[AX];
                int divisor = (byte) value;
                // The 8086 also rejects -128, which later CPUs accept.
                if (divisor == 0 || Math.abs(dividend / divisor) > 0x7F) {
                    interrupt(0);
                    return;
                }
                regs[AX] = (dividend % divisor & 0xFF) << 8 | (dividend / divisor & 0xFF);
            }
        }
    }

    private void unaryGroup16() {
        int value = readRm16();
        switch (reg) {
            case 0, 1 -> logic(value & fetch16(), true);
            case 2 -> writeRm16(~value);
            case 3 -> writeRm16(subtract(0, value, 0, true));
            case 4 -> {
                int product = regs[AX] * value;  // unsigned 32-bit
                regs[AX] = product & 0xFFFF;
                regs[DX] = product >>> 16;
                carry = overflow = regs[DX] != 0;
            }
            case 5 -> {
                int product = (short) regs[AX] * (short) value;
                regs[AX] = product & 0xFFFF;
                regs[DX] = product >>> 16;
                carry = overflow = product != (short) product;
            }
            case 6 -> {
                int dividend = regs[DX] << 16 | regs[AX];
                if (regs[DX] >= value) {  // also catches division by zero
                    interrupt(0);
                    return;
                }
                regs[AX] = Integer.divideUnsigned(dividend, value);
                regs[DX] = Integer.remainderUnsigned(dividend, value);
            }
            default -> {
                long dividend = regs[DX] << 16 | regs[AX];
                int divisor = (short) value;
                if (divisor == 0 || Math.abs(dividend / divisor) > 0x7FFF) {
                    interrupt(0);
                    return;
                }
                regs[AX] = (int) (dividend / divisor) & 0xFFFF;
                regs[DX] = (int) (dividend % divisor) & 0xFFFF;
            }
        }
    }

    private void decimalAdjust(boolean afterSubtraction) {
        int al = regs[AX] & 0xFF;
        int correction = 0;
        boolean decimalCarry = al > 0x99 || carry;
        if ((al & 0x0F) > 9 || adjust) {
            correction = 0x06;
            adjust = true;
            carry |= afterSubtraction && al < 6;
        }
        if (decimalCarry) {
            correction |= 0x60;
            carry = true;
        }
        int r = afterSubtraction ? al - correction : al + correction;
        setReg8(0, r);
        setResult8(r);
    }

    private void asciiAdjust(boolean afterSubtraction) {
        int al = regs[AX] & 0xFF;
        int ah = regs[AX] >> 8;
        adjust = carry = (al & 0x0F) > 9 || adjust;
        if (carry) {
            al += afterSubtraction ? -6 : 6;
            ah += afterSubtraction ? -1 : 1;
        }
        regs[AX] = (ah & 0xFF) << 8 | (al & 0x0F);
    }
}
