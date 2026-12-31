package tactcraft.console;

/**
 * The processor. Each access to memory is one cycle, as in the real one, which makes the time of every instruction right
 * by itself; {@link Bus} counts them. It has no decimal mode, like the one in such consoles.
 */
final class Cpu6502 {
    interface Bus {
        int read(int address);

        void write(int address, int value);

        /** A cycle in which it reads what nobody needs. */
        void idle();
    }

    private static final int CARRY = 1, ZERO = 2, NO_INTERRUPTS = 4, DECIMAL = 8, BREAK = 16, ALWAYS = 32, OVERFLOW = 64, NEGATIVE = 128;

    private final Bus bus;
    int a, x, y, stack = 0xFD, status = NO_INTERRUPTS | ALWAYS, pc;
    /** Somebody wants an interrupt: the line for one that cannot be refused, and the other one. */
    boolean urgent, wanted;
    /** The flag as the last instruction saw it: CLI, SEI and PLP work one instruction later. */
    private boolean refused = true;
    /** After an instruction that does not exist. Only a reset helps. */
    boolean stopped;

    Cpu6502(Bus bus) { this.bus = bus; }

    void reset() {
        stopped = false;
        urgent = false;
        refused = true;
        status |= NO_INTERRUPTS;
        stack = stack - 3 & 0xFF;
        for (int i = 0; i < 5; i++) {
            bus.idle();
        }
        pc = word(0xFFFC);
    }

    void state(State s) {
        a = s.of(a);
        x = s.of(x);
        y = s.of(y);
        stack = s.of(stack);
        status = s.of(status);
        pc = s.of(pc);
        urgent = s.of(urgent);
        wanted = s.of(wanted);
        refused = s.of(refused);
        stopped = s.of(stopped);
    }

    boolean isSane() { return ((a | x | y | stack | status) & ~0xFF) == 0 && (pc & ~0xFFFF) == 0; }

    private int next() {
        int value = bus.read(pc);
        pc = pc + 1 & 0xFFFF;
        return value;
    }

    private int word(int address) { return bus.read(address) | bus.read(address + 1 & 0xFFFF) << 8; }

    private int nextWord() { return next() | next() << 8; }

    private void push(int value) {
        bus.write(0x100 | stack, value);
        stack = stack - 1 & 0xFF;
    }

    private int pop() {
        stack = stack + 1 & 0xFF;
        return bus.read(0x100 | stack);
    }

    private void set(int flag, boolean on) { status = on ? status | flag : status & ~flag; }

    private int flags(int value) {
        status = status & ~(ZERO | NEGATIVE) | (value == 0 ? ZERO : 0) | value & NEGATIVE;
        return value;
    }

    // Where an instruction finds its number

    private int zero() { return next(); }

    private int zeroWith(int index) {
        int at = next();
        bus.idle();
        return at + index & 0xFF;
    }

    /** @param always whether it takes the longer way even within a page: when it writes */
    private int indexed(int base, int index, boolean always) {
        int at = base + index & 0xFFFF;
        if (always || (at & 0xFF00) != (base & 0xFF00)) {
            int wrong = base & 0xFF00 | at & 0xFF;
            if (wrong >= 0x2000 && wrong < 0x5000) {
                bus.read(wrong);  // somebody notices it there
            } else {
                bus.idle();
            }
        }
        return at;
    }

    private int throughX() {
        int at = next() + x;
        bus.idle();
        return bus.read(at & 0xFF) | bus.read(at + 1 & 0xFF) << 8;
    }

    private int throughY(boolean always) {
        int at = next();
        return indexed(bus.read(at) | bus.read(at + 1 & 0xFF) << 8, y, always);
    }

    /** The address for the eight ways in the middle of an instruction. */
    private int address(int code, boolean writes) {
        boolean withY = (code & 0xC0) == 0x80 && (code & 2) != 0;  // LDX, STX and their kind
        return switch (code >> 2 & 7) {
            case 0 -> throughX();
            case 1 -> zero();
            case 3 -> nextWord();
            case 4 -> throughY(writes);
            case 5 -> zeroWith(withY ? y : x);
            case 6 -> indexed(nextWord(), y, writes);
            default -> indexed(nextWord(), withY ? y : x, writes);
        };
    }

    private int operand(int code) {
        int way = code >> 2 & 7;
        if (way == 2 || way == 0 && (code & 1) == 0) {
            return next();
        }
        return bus.read(address(code, false));
    }

    private void add(int value) {
        int sum = a + value + (status & CARRY);
        set(CARRY, sum > 0xFF);
        set(OVERFLOW, (~(a ^ value) & (a ^ sum) & 0x80) != 0);
        a = flags(sum & 0xFF);
    }

    private void compare(int with, int value) {
        set(CARRY, with >= value);
        flags(with - value & 0xFF);
    }

    /** Shifts, rotations, one more, one less: the upper three bits say which. */
    private int change(int kind, int value) {
        int carry = status & CARRY;
        switch (kind) {
            case 0 -> { set(CARRY, value > 0x7F); value = value << 1; }
            case 1 -> { set(CARRY, value > 0x7F); value = value << 1 | carry; }
            case 2 -> { set(CARRY, (value & 1) != 0); value = value >> 1; }
            case 3 -> { set(CARRY, (value & 1) != 0); value = value >> 1 | carry << 7; }
            case 6 -> value--;
            default -> value++;
        }
        return flags(value & 0xFF);
    }

    private void calculate(int kind, int value) {
        switch (kind) {
            case 0 -> a = flags(a | value);
            case 1 -> a = flags(a & value);
            case 2 -> a = flags(a ^ value);
            case 3 -> add(value);
            case 5 -> a = flags(value);
            case 6 -> compare(a, value);
            default -> add(value ^ 0xFF);
        }
    }

    private void branch(boolean yes) {
        int by = (byte) next();
        if (yes) {
            bus.idle();
            int to = pc + by & 0xFFFF;
            if ((to & 0xFF00) != (pc & 0xFF00)) {
                bus.idle();
            }
            pc = to;
        }
    }

    private void interrupt(int vector, int with) {
        push(pc >> 8);
        push(pc & 0xFF);
        if (urgent) {
            urgent = false;
            vector = 0xFFFA;
        }
        push(status & ~BREAK | ALWAYS | with);
        status |= NO_INTERRUPTS;
        refused = true;
        pc = word(vector);
    }

    /** One instruction, or the way into an interrupt. */
    void step() {
        if (stopped) {
            bus.idle();
            return;
        }
        if (urgent || wanted && !refused) {
            bus.idle();
            bus.idle();
            interrupt(0xFFFE, 0);
            return;
        }
        boolean before = (status & NO_INTERRUPTS) != 0;
        int code = next();
        execute(code);
        // RTI is the one that works at once
        refused = code == 0x40 ? (status & NO_INTERRUPTS) != 0 : code == 0x58 || code == 0x78 || code == 0x28 ? before : (status & NO_INTERRUPTS) != 0;
    }

    private void execute(int code) {
        switch (code) {
            case 0x00 -> { next(); interrupt(0xFFFE, BREAK); }
            case 0x20 -> {
                int low = next();
                bus.idle();
                push(pc >> 8);
                push(pc & 0xFF);
                pc = low | next() << 8;
            }
            case 0x40 -> {
                bus.idle();
                bus.idle();
                status = pop() & ~BREAK | ALWAYS;
                pc = pop() | pop() << 8;
            }
            case 0x60 -> {
                bus.idle();
                bus.idle();
                pc = (pop() | pop() << 8) + 1 & 0xFFFF;
                bus.idle();
            }
            case 0x4C -> pc = nextWord();
            case 0x6C -> {
                int at = nextWord();
                pc = bus.read(at) | bus.read(at & 0xFF00 | at + 1 & 0xFF) << 8;
            }
            case 0x08 -> { bus.idle(); push(status | BREAK | ALWAYS); }
            case 0x28 -> { bus.idle(); bus.idle(); status = pop() & ~BREAK | ALWAYS; }
            case 0x48 -> { bus.idle(); push(a); }
            case 0x68 -> { bus.idle(); bus.idle(); a = flags(pop()); }
            case 0x10 -> branch((status & NEGATIVE) == 0);
            case 0x30 -> branch((status & NEGATIVE) != 0);
            case 0x50 -> branch((status & OVERFLOW) == 0);
            case 0x70 -> branch((status & OVERFLOW) != 0);
            case 0x90 -> branch((status & CARRY) == 0);
            case 0xB0 -> branch((status & CARRY) != 0);
            case 0xD0 -> branch((status & ZERO) == 0);
            case 0xF0 -> branch((status & ZERO) != 0);
            case 0x18 -> { bus.idle(); set(CARRY, false); }
            case 0x38 -> { bus.idle(); set(CARRY, true); }
            case 0x58 -> { bus.idle(); set(NO_INTERRUPTS, false); }
            case 0x78 -> { bus.idle(); set(NO_INTERRUPTS, true); }
            case 0xB8 -> { bus.idle(); set(OVERFLOW, false); }
            case 0xD8 -> { bus.idle(); set(DECIMAL, false); }
            case 0xF8 -> { bus.idle(); set(DECIMAL, true); }
            case 0x88 -> { bus.idle(); y = flags(y - 1 & 0xFF); }
            case 0xC8 -> { bus.idle(); y = flags(y + 1 & 0xFF); }
            case 0xCA -> { bus.idle(); x = flags(x - 1 & 0xFF); }
            case 0xE8 -> { bus.idle(); x = flags(x + 1 & 0xFF); }
            case 0x8A -> { bus.idle(); a = flags(x); }
            case 0x98 -> { bus.idle(); a = flags(y); }
            case 0xA8 -> { bus.idle(); y = flags(a); }
            case 0xAA -> { bus.idle(); x = flags(a); }
            case 0x9A -> { bus.idle(); stack = x; }
            case 0xBA -> { bus.idle(); x = flags(stack); }
            case 0x0A, 0x2A, 0x4A, 0x6A -> { bus.idle(); a = change(code >> 5, a); }
            case 0xEA, 0x1A, 0x3A, 0x5A, 0x7A, 0xDA, 0xFA -> bus.idle();
            case 0x24, 0x2C -> {
                int value = operand(code);
                status = status & ~(ZERO | OVERFLOW | NEGATIVE) | value & (OVERFLOW | NEGATIVE) | ((a & value) == 0 ? ZERO : 0);
            }
            case 0x84, 0x94, 0x8C -> bus.write(address(code & 0x3F, true), y);
            case 0x86, 0x96, 0x8E -> bus.write(address(code, true), x);
            case 0xA0, 0xA4, 0xAC -> y = flags(operand(code));
            case 0xB4 -> y = flags(bus.read(zeroWith(x)));
            case 0xBC -> y = flags(bus.read(indexed(nextWord(), x, false)));
            case 0xA2, 0xA6, 0xB6, 0xAE, 0xBE -> x = flags(operand(code));
            case 0xC0, 0xC4, 0xCC -> compare(y, operand(code));
            case 0xE0, 0xE4, 0xEC -> compare(x, operand(code));
            // Not in the handbook, but some games use them
            case 0x0B, 0x2B -> { a = flags(a & next()); set(CARRY, a > 0x7F); }
            case 0x4B -> a = change(2, a & next());
            case 0x6B -> {
                a = flags((a & next()) >> 1 | (status & CARRY) << 7);
                set(CARRY, (a & 0x40) != 0);
                set(OVERFLOW, (a >> 6 & 1 ^ a >> 5 & 1) != 0);
            }
            case 0xAB -> a = x = flags(next());
            case 0xCB -> {
                int value = next(), both = a & x;
                set(CARRY, both >= value);
                x = flags(both - value & 0xFF);
            }
            case 0x9C -> odd(x, y);
            case 0x9E -> odd(y, x);
            case 0x93, 0x9F, 0x9B, 0xBB, 0x8B -> stopped = true;  // even real ones disagree about these
            default -> regular(code);
        }
    }

    private void odd(int index, int value) {
        int base = nextWord(), at = indexed(base, index, true), result = value & (base >> 8) + 1;
        bus.write((at & 0xFF00) == (base & 0xFF00) ? at : result << 8 | at & 0xFF, result);
    }

    private void regular(int code) {
        int kind = code >> 5;
        switch (code & 3) {
            case 1 -> {
                if (kind == 4 && code != 0x89) {
                    bus.write(address(code, true), a);
                } else if (kind == 4) {
                    next();
                } else {
                    calculate(kind, operand(code));
                }
            }
            case 2 -> {
                if ((code & 0x1F) == 2 && kind < 4 || (code & 0x1F) == 0x12) {
                    stopped = true;
                } else if (kind == 4 || (code & 0x1F) == 2) {
                    next();
                } else {
                    int at = address(code, true), value = bus.read(at);
                    bus.write(at, value);
                    bus.write(at, change(kind, value));
                }
            }
            case 3 -> {
                if (kind == 4) {
                    bus.write(address(code, true), a & x);
                } else if (kind == 5) {
                    a = x = flags(bus.read(address(code, false)));
                } else if (code == 0xEB) {
                    add(next() ^ 0xFF);
                } else {
                    int at = address(code, true), value = bus.read(at);
                    bus.write(at, value);
                    value = change(kind, value);
                    bus.write(at, value);
                    calculate(kind, value);
                }
            }
            default -> operand(code == 0x80 ? 0x09 : code | 0x04);
        }
    }
}
