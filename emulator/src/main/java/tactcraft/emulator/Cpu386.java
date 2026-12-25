package tactcraft.emulator;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.Arrays;
import java.util.function.IntSupplier;

/**
 * Instruction-level Intel 80386, or an 80286 when asked: real mode, protected mode with tasks and gates, and on the
 * 386 also 32-bit code, paging and virtual 8086 mode. No coprocessor is fitted.
 *
 * <p>Not thread-safe: one thread at a time may use an instance.
 */
final class Cpu386 implements Cpu {
    static final int CF = 0x001, PF = 0x004, AF = 0x010, ZF = 0x040, SF = 0x080, TF = 0x100, IF = 0x200, DF = 0x400,
            OF = 0x800, IOPL = 0x3000, NT = 0x4000, RF = 0x10000, VM = 0x20000;
    private static final int PE = 1, EM = 4, TS = 8, PG = 0x80000000;
    private static final int DIVIDE = 0, DEBUG = 1, OVERFLOW = 4, BOUND = 5, BAD_OPCODE = 6, NO_COPROCESSOR = 7, DOUBLE_FAULT = 8,
            BAD_TSS = 10, NOT_PRESENT = 11, STACK = 12, PROTECTION = 13, PAGE = 14;
    private static final int[] MASK = {0xFF, 0xFFFF, -1}, SIGN = {0x80, 0x8000, 0x80000000}, SHIFT = {24, 16, 0}, BITS = {8, 16, 32};
    private static final int TLB = 256;

    /** Leaves an instruction that cannot be finished. One object is enough: what happened is in the fields of the CPU. */
    private static final class Fault extends RuntimeException {
        private static final long serialVersionUID = 1;

        Fault() { super(null, null, false, false); }
    }

    private static final Fault FAULT = new Fault();

    private final boolean is386;
    private final Memory mem;
    private final PortBus ports;
    private final IntSupplier acknowledge;

    private final int[] regs = new int[8];
    private int eip;

    // Segment registers with the hidden part that a descriptor fills in.
    private final int[] selector = new int[6], base = new int[6], rights = new int[6];
    private final long[] low = new long[6], high = new long[6];  // offsets that may be used; high is -1 when none
    private final boolean[] readable = new boolean[6], writable = new boolean[6];
    private boolean code32, stack32;
    private int cpl;

    private int gdtBase, gdtLimit, idtBase, idtLimit;
    private int ldt, ldtBase, ldtLimit, task, taskBase, taskLimit, taskRights;
    private int cr0, cr2, cr3;
    private final int[] debug = new int[8], test = new int[8];

    // ZF, SF and PF are derived on demand: most results are never tested.
    private int zeroSource, signSource, paritySource;
    private boolean carry, adjust, overflow, trap, interruptsOn, down, nested, resume, virtual;
    private int iopl;

    private boolean protect;  // protected mode, not virtual 8086 mode
    private boolean paging, user;
    private final int[] tlbRead = new int[TLB * 2], tlbWrite = new int[TLB * 2], tlbFrame = new int[TLB * 2];

    private boolean halted, shutDown, interruptLine, nmi, inhibitInterrupts;
    private int budget, executed;

    // Decode state of the current instruction.
    private int instructionStart, stackStart;
    private int segmentOverride, repeat;
    private int width;       // of an operand that is not a byte: 1 for 16 bits, 2 for 32
    private boolean wide;    // 32-bit addresses
    private int mod, reg, rm, eaSegment, eaOffset;
    private int faultVector, faultCode;
    private boolean faultHasCode;
    private int descLow, descHigh, descAddress;

    Cpu386(boolean is386, Memory mem, PortBus ports, IntSupplier acknowledge) {
        this.is386 = is386;
        this.mem = mem;
        this.ports = ports;
        this.acknowledge = acknowledge;
        reset();
    }

    @Override
    public void reset() {
        Arrays.fill(regs, 0);
        regs[DX] = is386 ? 0x0308 : 0;
        cr0 = cr2 = cr3 = 0;
        virtual = nested = resume = false;
        iopl = 0;
        cpl = 0;
        for (int i = 0; i < 6; i++) {
            setReal(i, 0);
            low[i] = 0;
            high[i] = 0xFFFF;
            rights[i] = 0x93;
        }
        setReal(CS, 0xF000);
        eip = 0xFFF0;
        code32 = stack32 = false;
        gdtBase = gdtLimit = idtBase = 0;
        idtLimit = 0x3FF;
        ldt = ldtBase = ldtLimit = task = taskBase = taskLimit = taskRights = 0;
        modeChanged();
        writeFlags(0, -1);
        halted = shutDown = nmi = inhibitInterrupts = false;
    }

    // ---- Host interface ----

    @Override
    public int getReg(int index) { return regs[index]; }

    @Override
    public void setReg(int index, int value) { regs[index] = value; }

    @Override
    public int getSeg(int index) { return selector[index]; }

    @Override
    public void setSeg(int index, int value) { setReal(index, value & 0xFFFF); }

    @Override
    public int getIp() { return eip; }

    @Override
    public void setIp(int value) { eip = value; }

    int getCr0() { return cr0; }

    @Override
    public boolean isHalted() { return halted; }

    @Override
    public boolean isShutDown() { return shutDown; }

    @Override
    public void setInterruptLine(boolean high) { interruptLine = high; }

    @Override
    public int executedInRun() { return executed; }

    @Override
    public void stop() { budget = executed; }

    @Override
    public void raiseNmi() { nmi = true; }

    @Override
    public int getFlags() {
        return 2 | (carry ? CF : 0) | (parity() ? PF : 0) | (adjust ? AF : 0) | (zeroSource == 0 ? ZF : 0)
                | (signSource < 0 ? SF : 0) | (trap ? TF : 0) | (interruptsOn ? IF : 0) | (down ? DF : 0)
                | (overflow ? OF : 0) | iopl << 12 | (nested ? NT : 0) | (resume ? RF : 0) | (virtual ? VM : 0);
    }

    @Override
    public void setFlags(int f) { writeFlags(f, -1); }

    /** Changes the flags in the mask, except VM. */
    private void writeFlags(int f, int mask) {
        setLowFlags(f);
        trap = (f & TF) != 0;
        down = (f & DF) != 0;
        overflow = (f & OF) != 0;
        if ((mask & IF) != 0) {
            interruptsOn = (f & IF) != 0;
        }
        if ((mask & IOPL) != 0) {
            iopl = f >> 12 & 3;
        }
        if ((mask & NT) != 0) {
            nested = (f & NT) != 0;
        }
        if ((mask & RF) != 0) {
            resume = (f & RF) != 0;
        }
    }

    private void setLowFlags(int f) {
        carry = (f & CF) != 0;
        paritySource = (f & PF) != 0 ? 0 : 1;
        adjust = (f & AF) != 0;
        zeroSource = (f & ZF) != 0 ? 0 : 1;
        signSource = (f & SF) != 0 ? -1 : 0;
    }

    @Override
    public int run(int maxInstructions) {
        budget = maxInstructions;
        executed = 0;
        while (executed < budget && !shutDown) {
            if (inhibitInterrupts) {
                inhibitInterrupts = false;
            } else if (nmi || interruptLine && interruptsOn) {
                acceptInterrupt();
            }
            if (halted) {
                break;
            }
            boolean singleStep = trap;
            executed++;
            instructionStart = eip;
            stackStart = regs[SP];
            try {
                step();
                if (singleStep) {
                    debug[6] |= 0x4000;
                    raise(DEBUG, false, 0);
                }
            } catch (Fault f) {
                eip = instructionStart;
                regs[SP] = stackStart;
                raise(faultVector, faultHasCode, faultCode);
            }
        }
        int result = executed;
        executed = 0;
        return result;
    }

    private boolean interruptPending() { return nmi || interruptLine && interruptsOn; }

    private void acceptInterrupt() {
        halted = false;
        if (nmi) {
            nmi = false;
            raise(2, false, 0);
        } else {
            raise(acknowledge.getAsInt() & 0xFF, false, 0);
        }
    }

    // ---- Faults and interrupts ----

    private Fault fault(int vector) {
        faultVector = vector;
        faultHasCode = false;
        return FAULT;
    }

    private Fault fault(int vector, int code) {
        faultVector = vector;
        faultCode = code;
        faultHasCode = true;
        return FAULT;
    }

    private static boolean contributes(int vector) { return vector == DIVIDE || vector >= BAD_TSS && vector <= PROTECTION; }

    /** Calls the handler. When that fails, the double fault handler, and then gives up. */
    private void raise(int vector, boolean hasCode, int code) {
        boolean doubled = false;
        while (true) {
            int stack = regs[SP], ip = eip;
            try {
                interrupt(vector, false, hasCode, code);
                return;
            } catch (Fault f) {
                regs[SP] = stack;
                eip = ip;
                if (doubled) {
                    shutDown = true;
                    return;
                }
                if (contributes(vector) && contributes(faultVector) || vector == PAGE && (contributes(faultVector) || faultVector == PAGE)) {
                    doubled = true;
                    vector = DOUBLE_FAULT;
                    hasCode = true;
                    code = 0;
                } else {
                    vector = faultVector;
                    hasCode = faultHasCode;
                    code = faultCode;
                }
            }
        }
    }

    private void interrupt(int vector, boolean software, boolean hasCode, int code) {
        if ((cr0 & PE) == 0) {
            if (vector * 4 + 3 > idtLimit) {
                throw fault(PROTECTION);
            }
            int target = systemRead32(idtBase + vector * 4);
            push(1, getFlags());
            push(1, selector[CS]);
            push(1, eip);
            interruptsOn = trap = false;
            setReal(CS, target >>> 16);
            eip = target & 0xFFFF;
            return;
        }
        int outside = software ? 0 : 1, where = vector * 8 + 2 + outside;
        if (vector * 8 + 7 > idtLimit) {
            throw fault(PROTECTION, where);
        }
        int first = systemRead32(idtBase + vector * 8), second = systemRead32(idtBase + vector * 8 + 4);
        int type = second >> 8 & 0x1F, dpl = second >> 13 & 3;
        if (type != 5 && type != 6 && type != 7 && !(is386 && (type == 14 || type == 15))) {
            throw fault(PROTECTION, where);
        }
        if (software && dpl < cpl) {
            throw fault(PROTECTION, where);
        }
        if ((second & 0x8000) == 0) {
            throw fault(NOT_PRESENT, where);
        }
        if (type == 5) {
            switchTask(first >>> 16, true, false);
            if (hasCode) {
                push((taskRights & 8) != 0 ? 2 : 1, code);
            }
            return;
        }
        int w = type >= 14 ? 2 : 1;
        int target = first >>> 16, offset = first & 0xFFFF | (w == 2 ? second & 0xFFFF0000 : 0);
        if ((target & ~3) == 0) {
            throw fault(PROTECTION, outside);
        }
        descriptor(target, PROTECTION, outside);
        int access = descHigh >> 8, codeDpl = access >> 5 & 3;
        if ((access & 0x18) != 0x18 || codeDpl > cpl) {
            throw fault(PROTECTION, target & ~3 | outside);
        }
        if ((access & 0x80) == 0) {
            throw fault(NOT_PRESENT, target & ~3 | outside);
        }
        int flags = getFlags(), oldCs = selector[CS], oldIp = eip;
        boolean conforming = (access & 4) != 0;
        if (!conforming && codeDpl < cpl) {
            if (virtual && codeDpl != 0) {
                throw fault(PROTECTION, target & ~3 | outside);
            }
            int codeLow = descLow, codeHigh = descHigh, codeAddress = descAddress;
            int oldSs = selector[SS], oldSp = regs[SP];
            boolean fromVirtual = virtual;
            int es = selector[ES], ds = selector[DS], fs = selector[FS], gs = selector[GS];
            enterStack(codeDpl);
            if (fromVirtual) {
                push(w, gs);
                push(w, fs);
                push(w, ds);
                push(w, es);
                for (int s : new int[] {ES, DS, FS, GS}) {
                    setNull(s, 0);
                }
            }
            push(w, oldSs);
            push(w, oldSp);
            descLow = codeLow;
            descHigh = codeHigh;
            descAddress = codeAddress;
        } else if (virtual) {
            throw fault(PROTECTION, target & ~3 | outside);
        }
        push(w, flags);
        push(w, oldCs);
        push(w, oldIp);
        if (hasCode) {
            push(w, code);
        }
        markAccessed();
        setCode(target & ~3 | cpl);
        checkTarget(offset);
        eip = offset;
        if ((type & 1) == 0) {
            interruptsOn = false;
        }
        trap = nested = resume = false;
    }

    /** Changes to the stack of an inner level, which the task keeps, and to that level. */
    private void enterStack(int level) {
        boolean new386 = (taskRights & 8) != 0;
        int at = new386 ? 4 + level * 8 : 2 + level * 4;
        if (at + (new386 ? 5 : 3) > taskLimit) {
            throw fault(BAD_TSS, task & ~3);
        }
        int newSp = new386 ? systemRead32(taskBase + at) : systemRead16(taskBase + at);
        int newSs = systemRead16(taskBase + at + (new386 ? 4 : 2));
        if ((newSs & ~3) == 0) {
            throw fault(BAD_TSS, 0);
        }
        descriptor(newSs, BAD_TSS, 0);
        int access = descHigh >> 8;
        if ((newSs & 3) != level || (access >> 5 & 3) != level || (access & 0x1A) != 0x12) {
            throw fault(BAD_TSS, newSs & ~3);
        }
        if ((access & 0x80) == 0) {
            throw fault(STACK, newSs & ~3);
        }
        markAccessed();
        virtual = false;
        cpl = level;
        modeChanged();
        setCache(SS, newSs);
        regs[SP] = stack32 ? newSp : regs[SP] & 0xFFFF0000 | newSp & 0xFFFF;
    }

    // ---- Segments ----

    private void modeChanged() {
        protect = (cr0 & PE) != 0 && !virtual;
        boolean paged = (cr0 & PG) != 0 && (cr0 & PE) != 0;
        if (paged != paging) {
            paging = paged;
            flushTlb();
        }
        user = cpl == 3;
    }

    /** As in real mode: only the base changes, so a limit set in protected mode stays. */
    private void setReal(int segment, int value) {
        selector[segment] = value;
        base[segment] = value << 4;
        readable[segment] = writable[segment] = true;
        if (high[segment] < 0) {
            low[segment] = 0;
            high[segment] = 0xFFFF;
        }
    }

    private void setVirtual(int segment, int value) {
        selector[segment] = value;
        base[segment] = value << 4;
        low[segment] = 0;
        high[segment] = 0xFFFF;
        rights[segment] = 0xF3;
        readable[segment] = writable[segment] = true;
    }

    private void setNull(int segment, int value) {
        selector[segment] = value;
        high[segment] = -1;
        readable[segment] = writable[segment] = false;
    }

    private int descriptorBase() { return descLow >>> 16 | (descHigh & 0xFF) << 16 | (is386 ? descHigh & 0xFF000000 : 0); }

    private int descriptorLimit() {
        int limit = descLow & 0xFFFF | (is386 ? descHigh & 0xF0000 : 0);
        return is386 && (descHigh & 0x800000) != 0 ? limit << 12 | 0xFFF : limit;
    }

    /** Fills the hidden part from the descriptor read last. */
    private void setCache(int segment, int value) {
        int access = descHigh >> 8 & 0xFF;
        boolean big = is386 && (descHigh & 0x400000) != 0;
        long limit = descriptorLimit() & 0xFFFFFFFFL;
        selector[segment] = value;
        base[segment] = descriptorBase();
        rights[segment] = access | (big ? 0x4000 : 0);
        boolean code = (access & 8) != 0;
        if (!code && (access & 4) != 0) {
            low[segment] = limit + 1;
            high[segment] = big ? 0xFFFFFFFFL : 0xFFFF;
        } else {
            low[segment] = 0;
            high[segment] = limit;
        }
        readable[segment] = !code || (access & 2) != 0;
        writable[segment] = !code && (access & 2) != 0;
        if (segment == SS) {
            stack32 = big;
        }
    }

    private void setCode(int value) {
        setCache(CS, value);
        code32 = (rights[CS] & 0x4000) != 0;
    }

    /** Reads a descriptor; faults when the selector points outside of its table. */
    private void descriptor(int value, int vector, int outside) {
        boolean local = (value & 4) != 0;
        int limit = local ? ldtLimit : gdtLimit, index = value & 0xFFF8;
        if (local && (ldt & ~3) == 0 || index + 7 > limit) {
            throw fault(vector, value & 0xFFFC | outside);
        }
        descAddress = (local ? ldtBase : gdtBase) + index;
        descLow = systemRead32(descAddress);
        descHigh = systemRead32(descAddress + 4);
    }

    private void markAccessed() {
        if ((descHigh & 0x100) == 0) {
            descHigh |= 0x100;
            systemWrite8(descAddress + 5, descHigh >> 8);
        }
    }

    private void loadSegment(int segment, int value) {
        if (!protect) {
            if (virtual) {
                setVirtual(segment, value);
            } else {
                setReal(segment, value);
            }
            return;
        }
        if ((value & 0xFFFC) == 0) {
            if (segment == SS) {
                throw fault(PROTECTION, 0);
            }
            setNull(segment, value);
            return;
        }
        descriptor(value, PROTECTION, 0);
        int access = descHigh >> 8, dpl = access >> 5 & 3, rpl = value & 3;
        if (segment == SS) {
            if (rpl != cpl || dpl != cpl || (access & 0x1A) != 0x12) {
                throw fault(PROTECTION, value & 0xFFFC);
            }
        } else if ((access & 0x10) == 0 || (access & 0x0A) == 8 || (access & 0x0C) != 0x0C && (rpl > dpl || cpl > dpl)) {
            throw fault(PROTECTION, value & 0xFFFC);
        }
        if ((access & 0x80) == 0) {
            throw fault(segment == SS ? STACK : NOT_PRESENT, value & 0xFFFC);
        }
        markAccessed();
        setCache(segment, value);
    }

    /** For segments that a return to an outer level leaves unreachable. */
    private void dropInnerSegments() {
        for (int s : new int[] {ES, DS, FS, GS}) {
            boolean conforming = (rights[s] & 0x0C) == 0x0C;
            if (high[s] >= 0 && !conforming && (rights[s] >> 5 & 3) < cpl) {
                setNull(s, 0);
            }
        }
    }

    private void checkTarget(int offset) {
        if ((offset & 0xFFFFFFFFL) > high[CS]) {
            throw fault(PROTECTION, 0);
        }
    }

    // ---- Memory ----

    private int linear(int segment, int offset, int size, boolean write) {
        long first = offset & 0xFFFFFFFFL;
        if (first + size - 1 > high[segment] || first < low[segment] || !(write ? writable : readable)[segment]) {
            throw segment == SS ? stackOrProtection(STACK) : stackOrProtection(PROTECTION);
        }
        return base[segment] + offset;
    }

    /** Real mode has no error codes. */
    private Fault stackOrProtection(int vector) { return (cr0 & PE) != 0 ? fault(vector, 0) : fault(vector); }

    private int physical(int address, boolean write) {
        if (!paging) {
            return address;
        }
        int page = address >>> 12, entry = page & TLB - 1 | (user ? TLB : 0);
        if ((write ? tlbWrite : tlbRead)[entry] != page + 1) {
            walk(address, write, entry);
        }
        return tlbFrame[entry] | address & 0xFFF;
    }

    private void walk(int address, boolean write, int entry) {
        int page = address >>> 12;
        int directoryAt = (cr3 & ~0xFFF) + (address >>> 22) * 4, directory = mem.read32(directoryAt);
        int tableAt = 0, table = 0;
        if ((directory & 1) != 0) {
            tableAt = (directory & ~0xFFF) + (page & 1023) * 4;
            table = mem.read32(tableAt);
        }
        boolean present = (directory & table & 1) != 0;
        // The 386 lets the system write to any page.
        if (!present || user && ((directory & table & 4) == 0 || write && (directory & table & 2) == 0)) {
            cr2 = address;
            throw fault(PAGE, (present ? 1 : 0) | (write ? 2 : 0) | (user ? 4 : 0));
        }
        if ((directory & 0x20) == 0) {
            mem.write32(directoryAt, directory | 0x20);
        }
        int used = table | 0x20 | (write ? 0x40 : 0);
        if (used != table) {
            mem.write32(tableAt, used);
        }
        tlbRead[entry] = page + 1;
        tlbWrite[entry] = (used & 0x40) != 0 && (!user || (directory & table & 2) != 0) ? page + 1 : 0;
        tlbFrame[entry] = table & ~0xFFF;
    }

    private void flushTlb() {
        Arrays.fill(tlbRead, 0);
        Arrays.fill(tlbWrite, 0);
    }

    private int linearRead8(int a) { return mem.read8(physical(a, false)); }

    private int linearRead16(int a) {
        return paging && (a & 0xFFF) == 0xFFF ? linearRead8(a) | linearRead8(a + 1) << 8 : mem.read16(physical(a, false));
    }

    private int linearRead32(int a) {
        return paging && (a & 0xFFF) > 0xFFC ? linearRead16(a) | linearRead16(a + 2) << 16 : mem.read32(physical(a, false));
    }

    private void linearWrite8(int a, int v) { mem.write8(physical(a, true), v); }

    private void linearWrite16(int a, int v) {
        if (paging && (a & 0xFFF) == 0xFFF) {
            physical(a + 1, true);
            linearWrite8(a, v);
            linearWrite8(a + 1, v >> 8);
        } else {
            mem.write16(physical(a, true), v);
        }
    }

    private void linearWrite32(int a, int v) {
        if (paging && (a & 0xFFF) > 0xFFC) {
            physical(a + 3, true);
            linearWrite16(a, v);
            linearWrite16(a + 2, v >>> 16);
        } else {
            mem.write32(physical(a, true), v);
        }
    }

    // The processor itself reads its tables with the rights of the system.
    private int systemRead16(int a) {
        boolean before = user;
        user = false;
        try {
            return linearRead16(a);
        } finally {
            user = before;
        }
    }

    private int systemRead32(int a) {
        boolean before = user;
        user = false;
        try {
            return linearRead32(a);
        } finally {
            user = before;
        }
    }

    private void systemWrite8(int a, int v) {
        boolean before = user;
        user = false;
        try {
            linearWrite8(a, v);
        } finally {
            user = before;
        }
    }

    private void systemWrite(int w, int a, int v) {
        boolean before = user;
        user = false;
        try {
            if (w == 2) {
                linearWrite32(a, v);
            } else {
                linearWrite16(a, v);
            }
        } finally {
            user = before;
        }
    }

    private int read(int w, int segment, int offset) {
        int a = linear(segment, offset, 1 << w, false);
        return w == 0 ? linearRead8(a) : w == 1 ? linearRead16(a) : linearRead32(a);
    }

    private void write(int w, int segment, int offset, int value) {
        int a = linear(segment, offset, 1 << w, true);
        if (w == 0) {
            linearWrite8(a, value);
        } else if (w == 1) {
            linearWrite16(a, value);
        } else {
            linearWrite32(a, value);
        }
    }

    private int fetch8() {
        int at = eip;
        if ((at & 0xFFFFFFFFL) > high[CS]) {
            throw stackOrProtection(PROTECTION);
        }
        eip = at + 1;
        return mem.read8(physical(base[CS] + at, false));
    }

    private int fetch16() {
        int at = eip;
        if ((at & 0xFFFFFFFFL) + 1 > high[CS]) {
            throw stackOrProtection(PROTECTION);
        }
        eip = at + 2;
        return linearRead16(base[CS] + at);
    }

    private int fetch32() {
        int at = eip;
        if ((at & 0xFFFFFFFFL) + 3 > high[CS]) {
            throw stackOrProtection(PROTECTION);
        }
        eip = at + 4;
        return linearRead32(base[CS] + at);
    }

    /** An immediate operand: a byte, a word or a double word. */
    private int fetch(int w) { return w == 0 ? fetch8() : w == 1 ? fetch16() : fetch32(); }

    private void push(int w, int value) {
        int sp = regs[SP] - (1 << w);
        if (stack32) {
            write(w, SS, sp, value);
            regs[SP] = sp;
        } else {
            sp &= 0xFFFF;
            write(w, SS, sp, value);
            regs[SP] = regs[SP] & 0xFFFF0000 | sp;
        }
    }

    private int pop(int w) {
        int value = peek(w, 0);
        release(1 << w);
        return value;
    }

    private int peek(int w, int distance) { return read(w, SS, stack32 ? regs[SP] + distance : regs[SP] + distance & 0xFFFF); }

    private void release(int bytes) { regs[SP] = stack32 ? regs[SP] + bytes : regs[SP] & 0xFFFF0000 | regs[SP] + bytes & 0xFFFF; }

    // ---- Operands ----

    private int get(int w, int r) {
        return w == 2 ? regs[r] : w == 1 ? regs[r] & 0xFFFF : r < 4 ? regs[r] & 0xFF : regs[r - 4] >> 8 & 0xFF;
    }

    private void set(int w, int r, int value) {
        if (w == 2) {
            regs[r] = value;
        } else if (w == 1) {
            regs[r] = regs[r] & 0xFFFF0000 | value & 0xFFFF;
        } else if (r < 4) {
            regs[r] = regs[r] & 0xFFFFFF00 | value & 0xFF;
        } else {
            regs[r - 4] = regs[r - 4] & 0xFFFF00FF | (value & 0xFF) << 8;
        }
    }

    private int segment(int usual) { return segmentOverride >= 0 ? segmentOverride : usual; }

    private void decodeModRm() {
        int b = fetch8();
        mod = b >> 6;
        reg = b >> 3 & 7;
        rm = b & 7;
        if (mod == 3) {
            return;
        }
        if (wide) {
            decodeWide();
        } else {
            decodeNarrow();
        }
    }

    private void decodeNarrow() {
        int offset, usual = DS;
        switch (rm) {
            case 0 -> offset = regs[BX] + regs[SI];
            case 1 -> offset = regs[BX] + regs[DI];
            case 2 -> { offset = regs[BP] + regs[SI]; usual = SS; }
            case 3 -> { offset = regs[BP] + regs[DI]; usual = SS; }
            case 4 -> offset = regs[SI];
            case 5 -> offset = regs[DI];
            case 6 -> {
                if (mod == 0) {
                    offset = fetch16();
                } else {
                    offset = regs[BP];
                    usual = SS;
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
        eaSegment = segment(usual);
    }

    private void decodeWide() {
        int offset, usual = DS;
        if (rm == 4) {
            int sib = fetch8(), index = sib >> 3 & 7, from = sib & 7;
            if (from == 5 && mod == 0) {
                offset = fetch32();
            } else {
                offset = regs[from];
                if (from == SP || from == BP) {
                    usual = SS;
                }
            }
            if (index != 4) {
                offset += regs[index] << (sib >> 6);
            }
        } else if (rm == 5 && mod == 0) {
            offset = fetch32();
        } else {
            offset = regs[rm];
            if (rm == BP) {
                usual = SS;
            }
        }
        if (mod == 1) {
            offset += (byte) fetch8();
        } else if (mod == 2) {
            offset += fetch32();
        }
        eaOffset = offset;
        eaSegment = segment(usual);
    }

    private int readRm(int w) { return mod == 3 ? get(w, rm) : read(w, eaSegment, eaOffset); }

    /** For an operand that is written back: faults now, before any flag changes. */
    private int readForWrite(int w) {
        if (mod == 3) {
            return get(w, rm);
        }
        int a = linear(eaSegment, eaOffset, 1 << w, true);
        if (paging) {
            physical(a, true);
            physical(a + (1 << w) - 1, true);
        }
        return read(w, eaSegment, eaOffset);
    }

    private void writeRm(int w, int value) {
        if (mod == 3) {
            set(w, rm, value);
        } else {
            write(w, eaSegment, eaOffset, value);
        }
    }

    private void needMemory() {
        if (mod == 3) {
            throw fault(BAD_OPCODE);
        }
    }

    // ---- Arithmetic ----

    private boolean parity() { return (Integer.bitCount(paritySource & 0xFF) & 1) == 0; }

    private void setResult(int w, int r) {
        zeroSource = r & MASK[w];
        signSource = r << SHIFT[w];
        paritySource = r;
    }

    private int add(int w, int a, int b, int carryIn) {
        int r = a + b + carryIn, carries = a & b | (a | b) & ~r;
        carry = (carries & SIGN[w]) != 0;
        adjust = (carries & 8) != 0;
        overflow = ((a ^ r) & (b ^ r) & SIGN[w]) != 0;
        setResult(w, r);
        return r & MASK[w];
    }

    private int subtract(int w, int a, int b, int borrow) {
        int r = a - b - borrow, borrows = ~a & b | (~a | b) & r;
        carry = (borrows & SIGN[w]) != 0;
        adjust = (borrows & 8) != 0;
        overflow = ((a ^ b) & (a ^ r) & SIGN[w]) != 0;
        setResult(w, r);
        return r & MASK[w];
    }

    private int logic(int w, int r) {
        carry = adjust = overflow = false;
        setResult(w, r);
        return r;
    }

    private int alu(int operation, int w, int a, int b) {
        return switch (operation) {
            case 0 -> add(w, a, b, 0);
            case 1 -> logic(w, a | b);
            case 2 -> add(w, a, b, carry ? 1 : 0);
            case 3 -> subtract(w, a, b, carry ? 1 : 0);
            case 4 -> logic(w, a & b);
            case 6 -> logic(w, a ^ b);
            default -> subtract(w, a, b, 0);
        };
    }

    private int increment(int w, int a) {
        boolean before = carry;
        int r = add(w, a, 1, 0);
        carry = before;
        return r;
    }

    private int decrement(int w, int a) {
        boolean before = carry;
        int r = subtract(w, a, 1, 0);
        carry = before;
        return r;
    }

    private int shift(int operation, int w, int value, int count) {
        count &= 31;
        if (count == 0) {
            return value;
        }
        int bits = BITS[w], sign = SIGN[w], mask = MASK[w], r;
        switch (operation) {
            case 0 -> {
                int n = count & bits - 1;
                r = n == 0 ? value : (value << n | value >>> bits - n) & mask;
                carry = (r & 1) != 0;
                overflow = carry != ((r & sign) != 0);
                return r;
            }
            case 1 -> {
                int n = count & bits - 1;
                r = n == 0 ? value : (value >>> n | value << bits - n) & mask;
                carry = (r & sign) != 0;
                overflow = ((r ^ r << 1) & sign) != 0;
                return r;
            }
            case 2, 3 -> {
                long all = value & 0xFFFFFFFFL | (carry ? 1L << bits : 0);
                int n = count % (bits + 1);
                long whole = (1L << bits + 1) - 1;
                if (n != 0) {
                    all = (operation == 2 ? all << n | all >>> bits + 1 - n : all >>> n | all << bits + 1 - n) & whole;
                }
                r = (int) all & mask;
                carry = (all >>> bits & 1) != 0;
                overflow = operation == 2 ? carry != ((r & sign) != 0) : ((r ^ r << 1) & sign) != 0;
                return r;
            }
            case 5 -> {
                long v = value & 0xFFFFFFFFL;
                r = (int) (v >>> count);
                carry = (v >>> count - 1 & 1) != 0;
                overflow = (value & sign) != 0;
            }
            case 7 -> {
                long v = value << SHIFT[w] >> SHIFT[w];
                r = (int) (v >> count) & mask;
                carry = (v >> count - 1 & 1) != 0;
                overflow = false;
            }
            default -> {
                long v = (value & 0xFFFFFFFFL) << count;
                r = (int) v & mask;
                carry = (v >>> bits & 1) != 0;
                overflow = carry != ((r & sign) != 0);
            }
        }
        adjust = false;
        setResult(w, r);
        return r;
    }

    private void doubleShift(boolean left, int count) {
        int w = width, value = readForWrite(w);
        count &= 31;
        if (count == 0) {
            return;
        }
        int filler = get(w, reg), r;
        if (w == 2) {
            r = left ? value << count | filler >>> 32 - count : value >>> count | filler << 32 - count;
            carry = (left ? value >>> 32 - count & 1 : value >>> count - 1 & 1) != 0;
        } else {
            // More than 16 is undefined; the 386 then goes on with the other operand.
            long three = (long) value << 32 | (long) filler << 16 | value;
            if (left) {
                r = (int) (three >>> 32 - count) & 0xFFFF;
                carry = (three >>> 48 - count & 1) != 0;
            } else {
                long back = (long) value << 32 | (long) filler << 16 | value;
                r = (int) (back >>> count) & 0xFFFF;
                carry = (back >>> count - 1 & 1) != 0;
            }
        }
        overflow = ((value ^ r) & SIGN[w]) != 0;
        adjust = false;
        setResult(w, r);
        writeRm(w, r);
    }

    private int multiply(int w, int a, int b) {
        long product = (long) (a << SHIFT[w] >> SHIFT[w]) * (b << SHIFT[w] >> SHIFT[w]);
        int r = (int) product;
        carry = overflow = product != r << SHIFT[w] >> SHIFT[w];
        return r;
    }

    // ---- Execution ----

    private void step() {
        segmentOverride = -1;
        repeat = 0;
        boolean operand32 = code32, address32 = code32;
        while (true) {
            int op = fetch8();
            switch (op) {
                case 0x26, 0x2E, 0x36, 0x3E -> segmentOverride = op >> 3 & 3;
                case 0x64, 0x65 -> {
                    need386();
                    segmentOverride = op - 0x60;
                }
                case 0x66 -> {
                    need386();
                    operand32 = !code32;
                }
                case 0x67 -> {
                    need386();
                    address32 = !code32;
                }
                case 0xF0 -> { }  // LOCK: there is only one bus master
                case 0xF2, 0xF3 -> repeat = op;
                default -> {
                    width = operand32 ? 2 : 1;
                    wide = address32;
                    execute(op);
                    return;
                }
            }
            if (eip - instructionStart > 14) {
                throw stackOrProtection(PROTECTION);  // too long
            }
        }
    }

    private void need386() {
        if (!is386) {
            throw fault(BAD_OPCODE);
        }
    }

    // HotSpot refuses to compile methods over 8000 bytes of bytecode, so keep this a dispatcher.
    private void execute(int op) {
        int w = width;
        if (op < 0x40) {
            executeLow(op);
            return;
        }
        switch (op >> 3) {
            case 0x08 -> set(w, op & 7, increment(w, get(w, op & 7)));
            case 0x09 -> set(w, op & 7, decrement(w, get(w, op & 7)));
            case 0x0A -> push(w, regs[op & 7]);
            case 0x0B -> {
                int value = pop(w);
                set(w, op & 7, value);
            }
            case 0x0C, 0x0D -> execute60(op);
            case 0x0E, 0x0F -> {
                int distance = (byte) fetch8();
                if (condition(op & 15)) {
                    jump(eip + distance);
                }
            }
            case 0x10, 0x11 -> executeMoves(op);
            case 0x12 -> {
                int value = get(w, AX);
                set(w, AX, get(w, op & 7));
                set(w, op & 7, value);
            }
            case 0x13 -> executeMisc98(op);
            case 0x14, 0x15 -> executeAccumulator(op);
            case 0x16 -> set(0, op & 7, fetch8());
            case 0x17 -> set(w, op & 7, fetch(w));
            case 0x18, 0x19 -> executeReturns(op);
            case 0x1A, 0x1B -> executeShiftsAndAdjust(op);
            case 0x1C, 0x1D -> executeLoopsAndPorts(op);
            default -> executeGroups(op);
        }
    }

    /** Within the segment. */
    private void jump(int target) {
        if (width == 1) {
            target &= 0xFFFF;
        }
        if ((target & 0xFFFFFFFFL) > high[CS]) {
            throw stackOrProtection(PROTECTION);
        }
        eip = target;
    }

    private void executeLow(int op) {
        int operation = op >> 3, w = (op & 1) == 0 ? 0 : width;
        switch (op & 7) {
            case 0, 1 -> {
                decodeModRm();
                if (operation == 7) {
                    subtract(w, readRm(w), get(w, reg), 0);
                } else {
                    writeRm(w, alu(operation, w, readForWrite(w), get(w, reg)));
                }
            }
            case 2, 3 -> {
                decodeModRm();
                int r = alu(operation, w, get(w, reg), readRm(w));
                if (operation != 7) {
                    set(w, reg, r);
                }
            }
            case 4, 5 -> {
                int r = alu(operation, w, get(w, AX), fetch(w));
                if (operation != 7) {
                    set(w, AX, r);
                }
            }
            case 6 -> push(width, selector[operation & 3]);  // 26, 2E, 36 and 3E never get here
            default -> {
                switch (op) {
                    case 0x0F -> executeExtended(fetch8());
                    case 0x27 -> decimalAdjust(false);
                    case 0x2F -> decimalAdjust(true);
                    case 0x37 -> asciiAdjust(false);
                    case 0x3F -> asciiAdjust(true);
                    default -> popSegment(operation & 3);
                }
            }
        }
    }

    private void popSegment(int segment) {
        int value = peek(width, 0) & 0xFFFF;
        loadSegment(segment, value);
        int bytes = 1 << width;
        release(bytes);
        if (segment == SS) {
            inhibitInterrupts = true;  // lets software load SS and SP as a pair
        }
    }

    private boolean condition(int code) {
        boolean result = switch (code >> 1) {
            case 0 -> overflow;
            case 1 -> carry;
            case 2 -> zeroSource == 0;
            case 3 -> carry || zeroSource == 0;
            case 4 -> signSource < 0;
            case 5 -> parity();
            case 6 -> signSource < 0 != overflow;
            default -> zeroSource == 0 || signSource < 0 != overflow;
        };
        return result == ((code & 1) == 0);
    }

    private void execute60(int op) {
        int w = width;
        switch (op) {
            case 0x60 -> {
                int sp = regs[SP];
                for (int r = 0; r < 8; r++) {
                    push(w, r == SP ? sp : regs[r]);
                }
            }
            case 0x61 -> {
                int[] values = new int[8];
                for (int r = 7; r >= 0; r--) {
                    values[r] = pop(w);
                }
                for (int r = 0; r < 8; r++) {
                    if (r != SP) {
                        set(w, r, values[r]);
                    }
                }
            }
            case 0x62 -> {
                decodeModRm();
                needMemory();
                int index = get(w, reg) << SHIFT[w] >> SHIFT[w];
                int first = read(w, eaSegment, eaOffset) << SHIFT[w] >> SHIFT[w];
                int last = read(w, eaSegment, eaOffset + (1 << w)) << SHIFT[w] >> SHIFT[w];
                if (index < first || index > last) {
                    throw fault(BOUND);
                }
            }
            case 0x63 -> {
                if (!protect) {
                    throw fault(BAD_OPCODE);
                }
                decodeModRm();
                int value = readForWrite(1), wanted = regs[reg] & 3;
                boolean raised = (value & 3) < wanted;
                if (raised) {
                    writeRm(1, value & ~3 | wanted);
                }
                setZero(raised);
            }
            case 0x68 -> push(w, fetch(w));
            case 0x69, 0x6B -> {
                decodeModRm();
                int value = readRm(w);
                set(w, reg, multiply(w, value, op == 0x69 ? fetch(w) : (byte) fetch8()));
            }
            case 0x6A -> push(w, (byte) fetch8());
            default -> executeString(op);
        }
    }

    private void setZero(boolean value) {
        if (value == (zeroSource == 0)) {
            return;
        }
        setLowFlags(getFlags() & ~ZF | (value ? ZF : 0));
    }

    private void executeMoves(int op) {
        int w = (op & 1) == 0 ? 0 : width;
        decodeModRm();
        switch (op) {
            case 0x80, 0x81, 0x82, 0x83 -> {
                int b = op == 0x83 ? (byte) fetch8() & MASK[w] : fetch(w);
                if (reg == 7) {
                    subtract(w, readRm(w), b, 0);
                } else {
                    writeRm(w, alu(reg, w, readForWrite(w), b));
                }
            }
            case 0x84, 0x85 -> logic(w, readRm(w) & get(w, reg));
            case 0x86, 0x87 -> {
                int value = readForWrite(w);
                writeRm(w, get(w, reg));
                set(w, reg, value);
            }
            case 0x88, 0x89 -> writeRm(w, get(w, reg));
            case 0x8A, 0x8B -> set(w, reg, readRm(w));
            case 0x8C -> {
                if (reg > (is386 ? 5 : 3)) {
                    throw fault(BAD_OPCODE);
                }
                writeRm(mod == 3 ? width : 1, selector[reg]);
            }
            case 0x8D -> {
                needMemory();
                set(width, reg, eaOffset);
            }
            case 0x8E -> {
                if (reg > (is386 ? 5 : 3) || reg == CS) {
                    throw fault(BAD_OPCODE);
                }
                loadSegment(reg, readRm(1));
                if (reg == SS) {
                    inhibitInterrupts = true;
                }
            }
            default -> {
                int value = pop(width);
                if (mod != 3 && wide && rm == 4 && usesStackPointer()) {
                    eaOffset += 1 << width;  // an address from ESP counts after the pop
                }
                writeRm(width, value);
            }
        }
    }

    /** Whether the SIB byte of the instruction, which follows its opcode, names ESP as the base. */
    private boolean usesStackPointer() {
        int at = instructionStart;
        while (true) {
            int b = linearRead8(base[CS] + at++);
            if (b == 0x8F) {
                return (linearRead8(base[CS] + at + 1) & 7) == SP;
            }
        }
    }

    private void executeMisc98(int op) {
        switch (op) {
            case 0x98 -> set(width, AX, width == 2 ? (short) regs[AX] : (byte) regs[AX]);
            case 0x99 -> set(width, DX, (get(width, AX) & SIGN[width]) != 0 ? -1 : 0);
            case 0x9A -> {
                int offset = fetch(width), target = fetch16();
                callFar(target, offset);
            }
            case 0x9B -> {
                if ((cr0 & (TS | 2)) == (TS | 2)) {
                    throw fault(NO_COPROCESSOR);
                }
            }
            case 0x9C -> {
                if (virtual && iopl < 3) {
                    throw fault(PROTECTION, 0);
                }
                push(width, visibleFlags());
            }
            case 0x9D -> {
                if (virtual && iopl < 3) {
                    throw fault(PROTECTION, 0);
                }
                int value = pop(width);
                popFlags(value, width);
            }
            case 0x9E -> setLowFlags(regs[AX] >> 8);
            default -> set(0, 4, getFlags());
        }
    }

    private int visibleFlags() {
        int f = getFlags() & ~(VM | RF);
        return is386 || protect ? f : f & 0x0FFF;
    }

    /** Which flags a program may change depends on its level. A 286 in real mode has only the old ones. */
    private void popFlags(int value, int w) {
        int mask = 0;
        if (is386 || protect) {
            mask |= NT;
            if (cpl == 0) {
                mask |= IOPL;
            }
        }
        if ((cr0 & PE) == 0 || cpl <= iopl) {
            mask |= IF;
        }
        writeFlags(value, mask);
        if (w == 2) {
            resume = false;
        }
    }

    private void executeAccumulator(int op) {
        int w = (op & 1) == 0 ? 0 : width;
        switch (op) {
            case 0xA0, 0xA1 -> set(w, AX, read(w, segment(DS), wide ? fetch32() : fetch16()));
            case 0xA2, 0xA3 -> write(w, segment(DS), wide ? fetch32() : fetch16(), regs[AX]);
            case 0xA8, 0xA9 -> logic(w, get(w, AX) & fetch(w));
            default -> executeString(op);
        }
    }

    private void executeString(int op) {
        if (repeat == 0) {
            stringIteration(op);
            return;
        }
        boolean compares = (op & 0xF6) == 0xA6;  // CMPS and SCAS
        int counter = wide ? 2 : 1;
        while (get(counter, CX) != 0) {
            stringIteration(op);
            int left = get(counter, CX) - 1;
            set(counter, CX, left);
            if (left == 0 || compares && (zeroSource == 0) != (repeat == 0xF3)) {
                return;
            }
            if (executed >= budget || trap || interruptPending()) {
                eip = instructionStart;  // resume here, prefixes included
                return;
            }
            executed++;
        }
    }

    private void stringIteration(int op) {
        int w = (op & 1) == 0 ? 0 : width, a = wide ? 2 : 1;
        int si = get(a, SI), di = get(a, DI), delta = down ? -(1 << w) : 1 << w;
        boolean usesSource = true, usesDestination = true;
        switch (op & 0xFE) {
            case 0xA4 -> write(w, ES, di, read(w, segment(DS), si));
            case 0xA6 -> {
                int first = read(w, segment(DS), si);
                subtract(w, first, read(w, ES, di), 0);
            }
            case 0xAA -> {
                usesSource = false;
                write(w, ES, di, regs[AX]);
            }
            case 0xAC -> {
                usesDestination = false;
                set(w, AX, read(w, segment(DS), si));
            }
            case 0x6C -> {
                usesSource = false;
                int port = regs[DX] & 0xFFFF;
                checkPort(port, w);
                int address = linear(ES, di, 1 << w, true);
                physical(address, true);
                write(w, ES, di, in(w, port));
            }
            case 0x6E -> {
                usesDestination = false;
                int port = regs[DX] & 0xFFFF;
                checkPort(port, w);
                out(w, port, read(w, segment(DS), si));
            }
            default -> {
                usesSource = false;
                subtract(w, get(w, AX), read(w, ES, di), 0);
            }
        }
        if (usesSource) {
            set(a, SI, si + delta);
        }
        if (usesDestination) {
            set(a, DI, di + delta);
        }
    }

    private void executeReturns(int op) {
        int w = width;
        switch (op) {
            case 0xC0, 0xC1 -> {
                decodeModRm();
                int size = op == 0xC0 ? 0 : w, count = fetch8();
                writeRm(size, shift(reg, size, readForWrite(size), count));
            }
            case 0xC2, 0xC3 -> {
                int extra = op == 0xC2 ? fetch16() : 0;
                int target = pop(w);
                release(extra);
                jump(target);
            }
            case 0xC4, 0xC5 -> {
                decodeModRm();
                loadPointer(op == 0xC4 ? ES : DS);
            }
            case 0xC6 -> {
                decodeModRm();
                writeRm(0, fetch8());
            }
            case 0xC7 -> {
                decodeModRm();
                writeRm(w, fetch(w));
            }
            case 0xC8 -> enter();
            case 0xC9 -> {
                int frame = stack32 ? regs[BP] : regs[BP] & 0xFFFF;
                int value = read(w, SS, frame);
                regs[SP] = stack32 ? frame : regs[SP] & 0xFFFF0000 | frame;
                release(1 << w);
                set(w, BP, value);
            }
            case 0xCA -> returnFar(fetch16());
            case 0xCB -> returnFar(0);
            case 0xCC -> interrupt(3, true, false, 0);
            case 0xCD -> {
                int vector = fetch8();
                if (virtual && iopl < 3) {
                    throw fault(PROTECTION, 0);
                }
                interrupt(vector, true, false, 0);
            }
            case 0xCE -> {
                if (overflow) {
                    interrupt(OVERFLOW, true, false, 0);
                }
            }
            default -> returnFromInterrupt();
        }
    }

    private void loadPointer(int segment) {
        needMemory();
        int offset = read(width, eaSegment, eaOffset);
        int value = read(1, eaSegment, eaOffset + (1 << width));
        loadSegment(segment, value);
        set(width, reg, offset);
        if (segment == SS) {
            inhibitInterrupts = true;
        }
    }

    private void enter() {
        int size = fetch16(), level = fetch8() & 31, w = width;
        push(w, regs[BP]);
        int frame = regs[SP];
        if (level > 0) {
            int bp = regs[BP];
            for (int i = 1; i < level; i++) {
                bp -= 1 << w;
                push(w, read(w, SS, stack32 ? bp : bp & 0xFFFF));
            }
            push(w, frame);
        }
        release(-size);
        set(w, BP, frame);
    }

    private void executeShiftsAndAdjust(int op) {
        switch (op) {
            case 0xD0, 0xD1, 0xD2, 0xD3 -> {
                int w = (op & 1) == 0 ? 0 : width;
                decodeModRm();
                writeRm(w, shift(reg, w, readForWrite(w), op < 0xD2 ? 1 : regs[CX] & 0xFF));
            }
            case 0xD4 -> {
                int divisor = fetch8();
                if (divisor == 0) {
                    throw fault(DIVIDE);
                }
                int al = regs[AX] & 0xFF;
                set(1, AX, al / divisor << 8 | al % divisor);
                setResult(0, regs[AX]);
            }
            case 0xD5 -> {
                int al = (regs[AX] >> 8 & 0xFF) * fetch8() + (regs[AX] & 0xFF) & 0xFF;
                set(1, AX, al);
                setResult(0, al);
            }
            case 0xD6 -> set(0, 0, carry ? 0xFF : 0);  // undocumented SALC
            case 0xD7 -> {
                int offset = regs[BX] + (regs[AX] & 0xFF);
                set(0, 0, read(0, segment(DS), wide ? offset : offset & 0xFFFF));
            }
            default -> {
                if ((cr0 & (EM | TS)) != 0) {
                    throw fault(NO_COPROCESSOR);
                }
                decodeModRm();  // nobody answers
            }
        }
    }

    private void executeLoopsAndPorts(int op) {
        int w = (op & 1) == 0 ? 0 : width;
        switch (op) {
            case 0xE0, 0xE1, 0xE2, 0xE3 -> {
                int distance = (byte) fetch8(), counter = wide ? 2 : 1;
                int left = get(counter, CX) - (op == 0xE3 ? 0 : 1);
                boolean some = (left & MASK[counter]) != 0;
                boolean taken = switch (op) {
                    case 0xE0 -> some && zeroSource != 0;
                    case 0xE1 -> some && zeroSource == 0;
                    case 0xE2 -> some;
                    default -> !some;
                };
                if (taken) {
                    jump(eip + distance);
                }
                set(counter, CX, left);
            }
            case 0xE4, 0xE5 -> {
                int port = fetch8();
                checkPort(port, w);
                set(w, AX, in(w, port));
            }
            case 0xE6, 0xE7 -> {
                int port = fetch8();
                checkPort(port, w);
                out(w, port, get(w, AX));
            }
            case 0xE8 -> {
                int distance = fetch(width);
                int from = eip;
                jump(from + distance);
                push(width, from);
            }
            case 0xE9 -> {
                int distance = fetch(width);
                jump(eip + distance);
            }
            case 0xEA -> {
                int offset = fetch(width), target = fetch16();
                jumpFar(target, offset);
            }
            case 0xEB -> {
                int distance = (byte) fetch8();
                jump(eip + distance);
            }
            case 0xEC, 0xED -> {
                int port = regs[DX] & 0xFFFF;
                checkPort(port, w);
                set(w, AX, in(w, port));
            }
            default -> {
                int port = regs[DX] & 0xFFFF;
                checkPort(port, w);
                out(w, port, get(w, AX));
            }
        }
    }

    private int in(int w, int port) {
        return w == 0 ? ports.in8(port) : w == 1 ? ports.in16(port) : ports.in16(port) & 0xFFFF | ports.in16(port + 2 & 0xFFFF) << 16;
    }

    private void out(int w, int port, int value) {
        if (w == 0) {
            ports.out8(port, value & 0xFF);
        } else {
            ports.out16(port, value & 0xFFFF);
            if (w == 2) {
                ports.out16(port + 2 & 0xFFFF, value >>> 16);
            }
        }
    }

    /** Outside of the system only the ports that the task lists may be used. */
    private void checkPort(int port, int w) {
        if ((cr0 & PE) == 0 || !virtual && cpl <= iopl) {
            return;
        }
        if ((taskRights & 8) != 0 && taskLimit >= 0x67) {
            int at = systemRead16(taskBase + 0x66) + (port >> 3);
            if (at + 1 <= taskLimit && (systemRead16(taskBase + at) >> (port & 7) & (1 << (1 << w)) - 1) == 0) {
                return;
            }
        }
        throw fault(PROTECTION, 0);
    }

    private void needSystem() {
        if (cpl != 0) {
            throw fault(PROTECTION, 0);
        }
    }

    private void executeGroups(int op) {
        switch (op) {
            case 0xF1 -> interrupt(DEBUG, true, false, 0);
            case 0xF4 -> {
                needSystem();
                halted = true;
            }
            case 0xF5 -> carry = !carry;
            case 0xF6 -> {
                decodeModRm();
                unaryGroup(0);
            }
            case 0xF7 -> {
                decodeModRm();
                unaryGroup(width);
            }
            case 0xF8 -> carry = false;
            case 0xF9 -> carry = true;
            case 0xFA -> {
                checkInterruptFlag();
                interruptsOn = false;
            }
            case 0xFB -> {
                checkInterruptFlag();
                inhibitInterrupts |= !interruptsOn;  // takes effect after the next instruction
                interruptsOn = true;
            }
            case 0xFC -> down = false;
            case 0xFD -> down = true;
            case 0xFE -> {
                decodeModRm();
                if (reg > 1) {
                    throw fault(BAD_OPCODE);
                }
                int value = readForWrite(0);
                writeRm(0, reg == 0 ? increment(0, value) : decrement(0, value));
            }
            default -> {
                decodeModRm();
                jumpGroup();
            }
        }
    }

    private void checkInterruptFlag() {
        if ((cr0 & PE) != 0 && (virtual ? iopl < 3 : cpl > iopl)) {
            throw fault(PROTECTION, 0);
        }
    }

    private void jumpGroup() {
        int w = width;
        switch (reg) {
            case 0 -> writeRm(w, increment(w, readForWrite(w)));
            case 1 -> writeRm(w, decrement(w, readForWrite(w)));
            case 2 -> {
                int target = readRm(w), from = eip;
                jump(target);
                push(w, from);
            }
            case 3, 5 -> {
                needMemory();
                int offset = read(w, eaSegment, eaOffset), target = read(1, eaSegment, eaOffset + (1 << w));
                if (reg == 3) {
                    callFar(target, offset);
                } else {
                    jumpFar(target, offset);
                }
            }
            case 4 -> jump(readRm(w));
            case 6 -> push(w, readRm(w));
            default -> throw fault(BAD_OPCODE);
        }
    }

    private void unaryGroup(int w) {
        switch (reg) {
            case 0, 1 -> {
                int value = readRm(w);
                logic(w, value & fetch(w));
            }
            case 2 -> writeRm(w, ~readForWrite(w));
            case 3 -> writeRm(w, subtract(w, 0, readForWrite(w), 0));
            case 4 -> {
                long product = (get(w, AX) & 0xFFFFFFFFL) * (readRm(w) & 0xFFFFFFFFL);
                storeProduct(w, product);
                carry = overflow = product >>> BITS[w] != 0;
            }
            case 5 -> {
                long product = (long) (get(w, AX) << SHIFT[w] >> SHIFT[w]) * (readRm(w) << SHIFT[w] >> SHIFT[w]);
                storeProduct(w, product);
                carry = overflow = product != (int) product << SHIFT[w] >> SHIFT[w];
            }
            default -> divide(w, reg == 7);
        }
    }

    private void storeProduct(int w, long product) {
        if (w == 0) {
            set(1, AX, (int) product);
        } else {
            set(w, AX, (int) product);
            set(w, DX, (int) (product >>> BITS[w]));
        }
    }

    private void divide(int w, boolean signed) {
        int value = readRm(w);
        if (value == 0) {
            throw fault(DIVIDE);
        }
        long dividend = w == 0 ? regs[AX] & 0xFFFF : (get(w, DX) & 0xFFFFFFFFL) << BITS[w] | get(w, AX) & 0xFFFFFFFFL;
        long quotient, remainder;
        if (signed) {
            int spare = 64 - 2 * BITS[w];
            dividend = dividend << spare >> spare;
            long divisor = value << SHIFT[w] >> SHIFT[w];
            quotient = dividend / divisor;
            remainder = dividend % divisor;
            if (quotient != (int) quotient << SHIFT[w] >> SHIFT[w] || dividend == Long.MIN_VALUE && divisor == -1) {
                throw fault(DIVIDE);
            }
        } else {
            long divisor = value & 0xFFFFFFFFL;
            quotient = Long.divideUnsigned(dividend, divisor);
            remainder = Long.remainderUnsigned(dividend, divisor);
            if (quotient >>> BITS[w] != 0) {
                throw fault(DIVIDE);
            }
        }
        if (w == 0) {
            set(1, AX, ((int) remainder & 0xFF) << 8 | (int) quotient & 0xFF);
        } else {
            set(w, AX, (int) quotient);
            set(w, DX, (int) remainder);
        }
    }

    private void decimalAdjust(boolean afterSubtraction) {
        int al = regs[AX] & 0xFF, correction = 0;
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
        set(0, 0, r);
        setResult(0, r);
    }

    private void asciiAdjust(boolean afterSubtraction) {
        adjust = carry = (regs[AX] & 0x0F) > 9 || adjust;
        int ax = regs[AX];
        if (carry) {
            ax += afterSubtraction ? -0x106 : 0x106;
        }
        set(1, AX, ax & 0xFF0F);
    }

    // ---- Two-byte opcodes ----

    private void executeExtended(int op) {
        if (op < 0x07) {
            switch (op) {
                case 0x00 -> taskGroup();
                case 0x01 -> tableGroup();
                case 0x02, 0x03 -> inspect(op == 0x03);
                case 0x06 -> {
                    needSystem();
                    cr0 &= ~TS;
                }
                default -> throw fault(BAD_OPCODE);
            }
            return;
        }
        need386();
        int w = width;
        switch (op >> 4) {
            case 0x2 -> controlRegisters(op);
            case 0x8 -> {
                int distance = fetch(w);
                if (condition(op & 15)) {
                    jump(eip + distance);
                }
            }
            case 0x9 -> {
                decodeModRm();
                writeRm(0, condition(op & 15) ? 1 : 0);
            }
            case 0xA -> executeExtendedA(op);
            case 0xB -> executeExtendedB(op);
            default -> throw fault(BAD_OPCODE);
        }
    }

    private void executeExtendedA(int op) {
        int w = width;
        switch (op) {
            case 0xA0 -> push(w, selector[FS]);
            case 0xA1 -> popSegment(FS);
            case 0xA8 -> push(w, selector[GS]);
            case 0xA9 -> popSegment(GS);
            case 0xA3, 0xAB -> {
                decodeModRm();
                bitString(op == 0xA3 ? 0 : 1);
            }
            case 0xA4, 0xA5, 0xAC, 0xAD -> {
                decodeModRm();
                doubleShift(op < 0xA8, (op & 1) == 0 ? fetch8() : regs[CX] & 0xFF);
            }
            case 0xAF -> {
                decodeModRm();
                set(w, reg, multiply(w, get(w, reg), readRm(w)));
            }
            default -> throw fault(BAD_OPCODE);
        }
    }

    private void executeExtendedB(int op) {
        int w = width;
        if (op < 0xB2 || op == 0xB8 || op == 0xB9) {
            throw fault(BAD_OPCODE);
        }
        decodeModRm();
        switch (op) {
            case 0xB2 -> loadPointer(SS);
            case 0xB3 -> bitString(2);
            case 0xB4 -> loadPointer(FS);
            case 0xB5 -> loadPointer(GS);
            case 0xB6 -> set(w, reg, readRm(0));
            case 0xB7 -> set(w, reg, readRm(1));
            case 0xBA -> {
                if (reg < 4) {
                    throw fault(BAD_OPCODE);
                }
                int bit = fetch8();
                bitOperation(reg - 4, bit);
            }
            case 0xBB -> bitString(3);
            case 0xBC, 0xBD -> {
                int value = readRm(w);
                setZero(value == 0);
                if (value != 0) {
                    set(w, reg, op == 0xBC ? Integer.numberOfTrailingZeros(value) : 31 - Integer.numberOfLeadingZeros(value));
                }
            }
            case 0xBE -> set(w, reg, (byte) readRm(0));
            default -> set(w, reg, (short) readRm(1));
        }
    }

    /** The bit number comes from a register and may point far outside of the operand. */
    private void bitString(int operation) {
        int bit = get(width, reg) << SHIFT[width] >> SHIFT[width];
        if (mod != 3) {
            eaOffset += (bit >> 3 + width) << width;
            if (!wide) {
                eaOffset &= 0xFFFF;
            }
        }
        bitOperation(operation, bit);
    }

    private void bitOperation(int operation, int bit) {
        int w = width, single = 1 << (bit & BITS[w] - 1);
        int value = operation == 0 ? readRm(w) : readForWrite(w);
        if (operation != 0) {
            writeRm(w, operation == 1 ? value | single : operation == 2 ? value & ~single : value ^ single);
        }
        carry = (value & single) != 0;
    }

    private void controlRegisters(int op) {
        decodeModRm();
        needSystem();
        switch (op) {
            case 0x20 -> regs[rm] = switch (reg) {
                case 0 -> cr0;
                case 2 -> cr2;
                case 3 -> cr3;
                default -> throw fault(BAD_OPCODE);
            };
            case 0x21 -> regs[rm] = debug[reg];
            case 0x22 -> {
                switch (reg) {
                    case 0 -> setCr0(regs[rm]);
                    case 2 -> cr2 = regs[rm];
                    case 3 -> {
                        cr3 = regs[rm];
                        flushTlb();
                    }
                    default -> throw fault(BAD_OPCODE);
                }
            }
            case 0x23 -> debug[reg] = regs[rm];
            case 0x24 -> regs[rm] = test[reg];
            case 0x26 -> test[reg] = regs[rm];
            default -> throw fault(BAD_OPCODE);
        }
    }

    private void setCr0(int value) {
        if ((value & PG) != 0 && (value & PE) == 0) {
            throw fault(PROTECTION, 0);
        }
        boolean wasProtected = (cr0 & PE) != 0;
        cr0 = value & (PG | 0x1F);
        if (wasProtected && (cr0 & PE) == 0) {
            cpl = 0;
        }
        modeChanged();
        flushTlb();
    }

    private void tableGroup() {
        decodeModRm();
        if (reg == 4) {
            writeRm(mod == 3 ? width : 1, is386 ? cr0 : cr0 & 0xF | 0xFFF0);
            return;
        }
        if (reg == 6) {
            needSystem();
            int value = readRm(1);
            setCr0(cr0 & ~0xE | value & 0xF);  // cannot leave protected mode
            return;
        }
        if (reg > 3) {
            throw fault(BAD_OPCODE);
        }
        needMemory();
        if (reg < 2) {
            write(1, eaSegment, eaOffset, reg == 0 ? gdtLimit : idtLimit);
            int address = reg == 0 ? gdtBase : idtBase;
            write(2, eaSegment, eaOffset + 2, is386 ? address : address | 0xFF000000);
            return;
        }
        needSystem();
        int limit = read(1, eaSegment, eaOffset);
        int address = read(2, eaSegment, eaOffset + 2) & (width == 2 ? -1 : 0xFFFFFF);
        if (reg == 2) {
            gdtLimit = limit;
            gdtBase = address;
        } else {
            idtLimit = limit;
            idtBase = address;
        }
    }

    private void taskGroup() {
        if (!protect) {
            throw fault(BAD_OPCODE);
        }
        decodeModRm();
        switch (reg) {
            case 0 -> writeRm(mod == 3 ? width : 1, ldt);
            case 1 -> writeRm(mod == 3 ? width : 1, task);
            case 2 -> {
                needSystem();
                loadLdt(readRm(1), PROTECTION);
            }
            case 3 -> {
                needSystem();
                int value = readRm(1);
                if ((value & 0xFFFC) == 0 || (value & 4) != 0) {
                    throw fault(PROTECTION, value & 0xFFFC);
                }
                descriptor(value, PROTECTION, 0);
                int type = descHigh >> 8 & 0x1F;
                if (type != 1 && !(is386 && type == 9)) {
                    throw fault(PROTECTION, value & 0xFFFC);
                }
                if ((descHigh & 0x8000) == 0) {
                    throw fault(NOT_PRESENT, value & 0xFFFC);
                }
                setTask(value);
                systemWrite8(descAddress + 5, descHigh >> 8 | 2);
            }
            case 4, 5 -> {
                int value = readRm(1);
                setZero(canAccess(value, reg == 5));
            }
            default -> throw fault(BAD_OPCODE);
        }
    }

    private void setTask(int value) {
        task = value;
        taskBase = descriptorBase();
        taskLimit = descriptorLimit();
        taskRights = descHigh >> 8 & 0xFF | 2;
    }

    private void loadLdt(int value, int vector) {
        if ((value & 0xFFFC) != 0) {
            if ((value & 4) != 0) {
                throw fault(vector, value & 0xFFFC);
            }
            descriptor(value, vector, 0);
            if ((descHigh >> 8 & 0x1F) != 2) {
                throw fault(vector, value & 0xFFFC);
            }
            if ((descHigh & 0x8000) == 0) {
                throw fault(vector == BAD_TSS ? BAD_TSS : NOT_PRESENT, value & 0xFFFC);
            }
            ldtBase = descriptorBase();
            ldtLimit = descriptorLimit();
        }
        ldt = value;
    }

    /** Whether the selector is inside of its table; then the descriptor is read. */
    private boolean find(int value) {
        boolean local = (value & 4) != 0;
        if ((value & 0xFFFC) == 0 || local && (ldt & ~3) == 0 || (value & 0xFFF8) + 7 > (local ? ldtLimit : gdtLimit)) {
            return false;
        }
        descriptor(value, PROTECTION, 0);
        return true;
    }

    private boolean visible(int value) {
        int access = descHigh >> 8, dpl = access >> 5 & 3;
        return (access & 0x1C) == 0x1C || cpl <= dpl && (value & 3) <= dpl;
    }

    private boolean canAccess(int value, boolean write) {
        if (!find(value) || !visible(value)) {
            return false;
        }
        int access = descHigh >> 8;
        return (access & 0x10) != 0 && (write ? (access & 0x0A) == 2 : (access & 0x0A) != 8);
    }

    /** LAR and LSL. */
    private void inspect(boolean limit) {
        if (!protect) {
            throw fault(BAD_OPCODE);
        }
        decodeModRm();
        int value = readRm(1), type;
        boolean valid = find(value) && visible(value);
        if (valid && (type = descHigh >> 8 & 0x1F) < 0x10) {
            valid = switch (type) {
                case 1, 2, 3 -> true;
                case 4, 5 -> !limit;
                case 9, 11 -> is386;
                case 12 -> is386 && !limit;
                default -> false;
            };
        }
        if (valid) {
            set(width, reg, limit ? descriptorLimit() : descHigh & (width == 2 ? 0x00F0FF00 : 0xFF00));
        }
        setZero(valid);
    }

    // ---- Far transfers ----

    private void jumpFar(int target, int offset) {
        if (!protect) {
            realTarget(target, offset);
            return;
        }
        if ((target & 0xFFFC) == 0) {
            throw fault(PROTECTION, 0);
        }
        descriptor(target, PROTECTION, 0);
        int access = descHigh >> 8, type = access & 0x1F;
        if ((access & 0x10) != 0) {
            checkDirect(target, access);
            enterCode(target, offset);
            return;
        }
        checkSystemTarget(target, access);
        if (type == 1 || type == 9) {
            switchTask(target, false, false);
        } else if (type == 5) {
            switchTask(descLow >>> 16, false, false);
        } else {
            int gateOffset = descLow & 0xFFFF | (type == 12 ? descHigh & 0xFFFF0000 : 0), gate = descLow >>> 16;
            gateTarget(gate);
            int codeDpl = descHigh >> 13 & 3;
            if ((descHigh & 0x400) == 0 && codeDpl != cpl) {
                throw fault(PROTECTION, gate & 0xFFFC);
            }
            enterCode(gate, gateOffset);
        }
    }

    private void realTarget(int target, int offset) {
        if (width == 1) {
            offset &= 0xFFFF;
        }
        if (virtual) {
            setVirtual(CS, target);
        } else {
            setReal(CS, target);
        }
        if ((offset & 0xFFFFFFFFL) > high[CS]) {
            throw stackOrProtection(PROTECTION);
        }
        eip = offset;
    }

    /** A jump or call straight into a code segment stays at the level. */
    private void checkDirect(int target, int access) {
        int dpl = access >> 5 & 3;
        boolean allowed = (access & 8) != 0 && ((access & 4) != 0 ? dpl <= cpl : (target & 3) <= cpl && dpl == cpl);
        if (!allowed) {
            throw fault(PROTECTION, target & 0xFFFC);
        }
        if ((access & 0x80) == 0) {
            throw fault(NOT_PRESENT, target & 0xFFFC);
        }
    }

    private void enterCode(int target, int offset) {
        if ((offset & 0xFFFFFFFFL) > (descriptorLimit() & 0xFFFFFFFFL)) {
            throw fault(PROTECTION, 0);
        }
        markAccessed();
        setCode(target & 0xFFFC | cpl);
        eip = offset;
    }

    private void checkSystemTarget(int target, int access) {
        int type = access & 0x1F, dpl = access >> 5 & 3;
        boolean known = type == 1 || type == 4 || type == 5 || is386 && (type == 9 || type == 12);
        if (!known || dpl < cpl || dpl < (target & 3)) {
            throw fault(PROTECTION, target & 0xFFFC);
        }
        if ((access & 0x80) == 0) {
            throw fault(NOT_PRESENT, target & 0xFFFC);
        }
    }

    /** Reads the code segment that a gate leads to. */
    private void gateTarget(int gate) {
        if ((gate & 0xFFFC) == 0) {
            throw fault(PROTECTION, 0);
        }
        descriptor(gate, PROTECTION, 0);
        int access = descHigh >> 8;
        if ((access & 0x18) != 0x18 || (access >> 5 & 3) > cpl) {
            throw fault(PROTECTION, gate & 0xFFFC);
        }
        if ((access & 0x80) == 0) {
            throw fault(NOT_PRESENT, gate & 0xFFFC);
        }
    }

    private void callFar(int target, int offset) {
        int w = width, from = eip, fromCs = selector[CS];
        if (!protect) {
            push(w, fromCs);
            push(w, from);
            realTarget(target, offset);
            return;
        }
        if ((target & 0xFFFC) == 0) {
            throw fault(PROTECTION, 0);
        }
        descriptor(target, PROTECTION, 0);
        int access = descHigh >> 8, type = access & 0x1F;
        if ((access & 0x10) != 0) {
            checkDirect(target, access);
            push(w, fromCs);
            push(w, from);
            enterCode(target, offset);
            return;
        }
        checkSystemTarget(target, access);
        if (type == 1 || type == 9) {
            switchTask(target, true, false);
            return;
        }
        if (type == 5) {
            switchTask(descLow >>> 16, true, false);
            return;
        }
        int gw = type == 12 ? 2 : 1, count = descHigh & 31, gate = descLow >>> 16;
        int gateOffset = descLow & 0xFFFF | (gw == 2 ? descHigh & 0xFFFF0000 : 0);
        gateTarget(gate);
        int codeDpl = descHigh >> 13 & 3;
        if ((descHigh & 0x400) == 0 && codeDpl < cpl) {
            int codeLow = descLow, codeHigh = descHigh, codeAddress = descAddress;
            int[] parameters = new int[count];
            for (int i = 0; i < count; i++) {
                parameters[i] = peek(gw, i << gw);
            }
            int oldSs = selector[SS], oldSp = regs[SP];
            enterStack(codeDpl);
            push(gw, oldSs);
            push(gw, oldSp);
            for (int i = count - 1; i >= 0; i--) {
                push(gw, parameters[i]);
            }
            descLow = codeLow;
            descHigh = codeHigh;
            descAddress = codeAddress;
        }
        push(gw, fromCs);
        push(gw, from);
        enterCode(gate, gateOffset);
    }

    private void returnFar(int extra) {
        int w = width;
        if (!protect) {
            int offset = pop(w), target = pop(w) & 0xFFFF;
            release(extra);
            realTarget(target, offset);
            return;
        }
        int offset = peek(w, 0), target = peek(w, 1 << w) & 0xFFFF;
        returnTo(target, offset, 2 << w, extra);
    }

    /** @param taken bytes on the stack before the parameters */
    private void returnTo(int target, int offset, int taken, int extra) {
        if ((target & 0xFFFC) == 0) {
            throw fault(PROTECTION, 0);
        }
        int rpl = target & 3, w = width;
        descriptor(target, PROTECTION, 0);
        int access = descHigh >> 8, dpl = access >> 5 & 3;
        if (rpl < cpl || (access & 0x18) != 0x18 || ((access & 4) != 0 ? dpl > rpl : dpl != rpl)) {
            throw fault(PROTECTION, target & 0xFFFC);
        }
        if ((access & 0x80) == 0) {
            throw fault(NOT_PRESENT, target & 0xFFFC);
        }
        if (rpl == cpl) {
            release(taken + extra);
            enterCode(target, offset);
            return;
        }
        int newSp = peek(w, taken + extra), newSs = peek(w, taken + extra + (1 << w)) & 0xFFFF;
        int codeLow = descLow, codeHigh = descHigh, codeAddress = descAddress;
        if ((newSs & 0xFFFC) == 0) {
            throw fault(PROTECTION, 0);
        }
        descriptor(newSs, PROTECTION, 0);
        int stackAccess = descHigh >> 8;
        if ((newSs & 3) != rpl || (stackAccess >> 5 & 3) != rpl || (stackAccess & 0x1A) != 0x12) {
            throw fault(PROTECTION, newSs & 0xFFFC);
        }
        if ((stackAccess & 0x80) == 0) {
            throw fault(STACK, newSs & 0xFFFC);
        }
        markAccessed();
        cpl = rpl;
        modeChanged();
        setCache(SS, newSs);
        regs[SP] = stack32 ? newSp : regs[SP] & 0xFFFF0000 | newSp & 0xFFFF;
        release(extra);
        descLow = codeLow;
        descHigh = codeHigh;
        descAddress = codeAddress;
        enterCode(target, offset);
        dropInnerSegments();
    }

    private void returnFromInterrupt() {
        int w = width;
        if (!protect) {
            if (virtual && iopl < 3) {
                throw fault(PROTECTION, 0);
            }
            int offset = pop(w), target = pop(w) & 0xFFFF, flags = pop(w);
            realTarget(target, offset);
            popFlags(flags, 1);
            return;
        }
        if (nested) {
            switchTask(systemRead16(taskBase), false, true);
            return;
        }
        int offset = peek(w, 0), target = peek(w, 1 << w) & 0xFFFF, flags = peek(w, 2 << w);
        if (w == 2 && (flags & VM) != 0 && cpl == 0) {
            int newSp = peek(2, 12), ss = peek(2, 16), es = peek(2, 20), ds = peek(2, 24), fs = peek(2, 28), gs = peek(2, 32);
            writeFlags(flags, -1);
            virtual = true;
            cpl = 3;
            modeChanged();
            code32 = stack32 = false;
            setVirtual(CS, target);
            setVirtual(SS, ss & 0xFFFF);
            setVirtual(ES, es & 0xFFFF);
            setVirtual(DS, ds & 0xFFFF);
            setVirtual(FS, fs & 0xFFFF);
            setVirtual(GS, gs & 0xFFFF);
            regs[SP] = newSp;
            eip = offset & 0xFFFF;
            return;
        }
        int before = cpl;
        int mask = NT | (w == 2 ? RF : 0) | (before == 0 ? IOPL : 0) | (before <= iopl ? IF : 0);
        returnTo(target, offset, 3 << w, 0);
        writeFlags(flags, mask);
    }

    // ---- Tasks ----

    /** @param link the new task returns to this one  @param back IRET: this task is over */
    private void switchTask(int target, boolean link, boolean back) {
        int vector = back ? BAD_TSS : PROTECTION;
        if ((target & 4) != 0 || (target & 0xFFFC) == 0) {
            throw fault(vector, target & 0xFFFC);
        }
        descriptor(target, vector, 0);
        int type = descHigh >> 8 & 0x1F;
        if ((type & 0x15) != 1 || (type & 8) != 0 && !is386 || (type & 2) != 0 != back) {
            throw fault(vector, target & 0xFFFC);
        }
        if ((descHigh & 0x8000) == 0) {
            throw fault(NOT_PRESENT, target & 0xFFFC);
        }
        boolean new386 = (type & 8) != 0, old386 = (taskRights & 8) != 0;
        int newBase = descriptorBase(), newLimit = descriptorLimit(), oldTask = task;
        if (newLimit < (new386 ? 0x67 : 0x2B)) {
            throw fault(BAD_TSS, target & 0xFFFC);
        }
        // Everything is read first, so that a fault happens in the old task.
        int[] saved = new int[17];
        int w = new386 ? 2 : 1, count = new386 ? 16 : 14, at = new386 ? 0x20 : 0x0E;
        for (int i = 0; i < count; i++) {
            saved[i] = new386 ? systemRead32(newBase + at + i * 4) : systemRead16(newBase + at + i * 2);
        }
        int newLdt = systemRead16(newBase + (new386 ? 0x60 : 0x2A)), newCr3 = new386 ? systemRead32(newBase + 0x1C) : cr3;

        int newAddress = descAddress, newHigh = descHigh, newLow = descLow;
        if (!link) {
            systemClearBusy();
        }
        int flags = getFlags() & (back ? ~NT : -1);
        int o = old386 ? 2 : 1, oldAt = old386 ? 0x20 : 0x0E;
        systemWrite(o, taskBase + oldAt, eip);
        systemWrite(o, taskBase + oldAt + (1 << o), flags);
        for (int i = 0; i < 8; i++) {
            systemWrite(o, taskBase + oldAt + (2 + i << o), regs[i]);
        }
        for (int i = 0; i < (old386 ? 6 : 4); i++) {
            systemWrite(1, taskBase + oldAt + (10 + i << o), selector[i]);
        }
        if (link) {
            systemWrite(1, newBase, oldTask);
        }
        descAddress = newAddress;
        descHigh = newHigh;
        descLow = newLow;
        if (!back) {
            systemWrite8(newAddress + 5, newHigh >> 8 | 2);
        }
        setTask(target);
        cr0 |= TS;
        if (new386 && paging) {
            cr3 = newCr3;
            flushTlb();
        }
        eip = instructionStart = saved[0];
        writeFlags(saved[1], -1);
        virtual = new386 && (saved[1] & VM) != 0;
        if (link) {
            nested = true;
        }
        for (int i = 0; i < 8; i++) {
            regs[i] = new386 ? saved[2 + i] : regs[i] & 0xFFFF0000 | saved[2 + i];
        }
        stackStart = regs[SP];
        for (int i = 0; i < 6; i++) {
            setNull(i, i < count - 10 ? saved[10 + i] & 0xFFFF : 0);
        }
        cpl = virtual ? 3 : selector[CS] & 3;
        modeChanged();
        loadLdt(newLdt, BAD_TSS);
        if (virtual) {
            code32 = stack32 = false;
            for (int i = 0; i < 6; i++) {
                setVirtual(i, selector[i]);
            }
            return;
        }
        int cs = selector[CS];
        if ((cs & 0xFFFC) == 0) {
            throw fault(BAD_TSS, 0);
        }
        descriptor(cs, BAD_TSS, 0);
        int access = descHigh >> 8, dpl = access >> 5 & 3;
        if ((access & 0x18) != 0x18 || ((access & 4) != 0 ? dpl > cpl : dpl != cpl)) {
            throw fault(BAD_TSS, cs & 0xFFFC);
        }
        if ((access & 0x80) == 0) {
            throw fault(NOT_PRESENT, cs & 0xFFFC);
        }
        markAccessed();
        setCode(cs);
        for (int i : new int[] {SS, ES, DS, FS, GS}) {
            try {
                loadSegment(i, selector[i]);
            } catch (Fault f) {
                throw faultVector == PROTECTION ? fault(BAD_TSS, faultCode) : f;
            }
        }
        checkTarget(eip);
    }

    private void systemClearBusy() {
        if ((task & 0xFFFC) != 0) {
            int address = gdtBase + (task & 0xFFF8) + 5;
            systemWrite8(address, linearSystemRead8(address) & ~2);
        }
    }

    private int linearSystemRead8(int a) {
        boolean before = user;
        user = false;
        try {
            return linearRead8(a);
        } finally {
            user = before;
        }
    }

    // ---- State ----

    @Override
    public void save(DataOutput out) throws IOException {
        for (int value : regs) {
            out.writeInt(value);
        }
        out.writeInt(eip);
        out.writeInt(getFlags());
        for (int i = 0; i < 6; i++) {
            out.writeShort(selector[i]);
            out.writeInt(base[i]);
            out.writeInt(rights[i]);
            out.writeLong(low[i]);
            out.writeLong(high[i]);
            out.writeBoolean(readable[i]);
            out.writeBoolean(writable[i]);
        }
        for (int value : hidden()) {
            out.writeInt(value);
        }
        for (int i = 0; i < 8; i++) {
            out.writeInt(debug[i]);
            out.writeInt(test[i]);
        }
        out.writeBoolean(code32);
        out.writeBoolean(stack32);
        out.writeBoolean(halted);
        out.writeBoolean(shutDown);
        out.writeBoolean(nmi);
        out.writeBoolean(inhibitInterrupts);
    }

    private int[] hidden() {
        return new int[] {cpl, gdtBase, gdtLimit, idtBase, idtLimit, ldt, ldtBase, ldtLimit, task, taskBase, taskLimit, taskRights,
                cr0, cr2, cr3};
    }

    @Override
    public void load(DataInput in) throws IOException {
        for (int i = 0; i < 8; i++) {
            regs[i] = in.readInt();
        }
        eip = in.readInt();
        int flags = in.readInt();
        for (int i = 0; i < 6; i++) {
            selector[i] = in.readUnsignedShort();
            base[i] = in.readInt();
            rights[i] = in.readInt();
            low[i] = in.readLong();
            high[i] = in.readLong();
            readable[i] = in.readBoolean();
            writable[i] = in.readBoolean();
        }
        cpl = in.readInt() & 3;
        gdtBase = in.readInt();
        gdtLimit = in.readInt();
        idtBase = in.readInt();
        idtLimit = in.readInt();
        ldt = in.readInt();
        ldtBase = in.readInt();
        ldtLimit = in.readInt();
        task = in.readInt();
        taskBase = in.readInt();
        taskLimit = in.readInt();
        taskRights = in.readInt();
        cr0 = in.readInt();
        cr2 = in.readInt();
        cr3 = in.readInt();
        for (int i = 0; i < 8; i++) {
            debug[i] = in.readInt();
            test[i] = in.readInt();
        }
        code32 = in.readBoolean();
        stack32 = in.readBoolean();
        halted = in.readBoolean();
        shutDown = in.readBoolean();
        nmi = in.readBoolean();
        inhibitInterrupts = in.readBoolean();
        writeFlags(flags, -1);
        virtual = (flags & VM) != 0;
        modeChanged();
        flushTlb();
    }
}
