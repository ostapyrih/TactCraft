package tactcraft.console;

/** The processor of the pocket console: something between an 8080 and a Z80. Every access to memory takes four clocks. */
final class Sm83 {
    interface Bus {
        int read(int address);

        void write(int address, int value);

        /** Four clocks without the bus. */
        void idle();

        /** The instruction STOP. */
        void stop();

        /** Interrupts that are both wanted and allowed, as bits. */
        int pending();

        void acknowledge(int bit);
    }

    private static final int Z = 0x80, N = 0x40, H = 0x20, C = 0x10;

    private final Bus bus;
    /** B, C, D, E, H, L, F, A: in the order of the instruction codes, with F where (HL) would be. */
    private final int[] r = {0x00, 0x13, 0x00, 0xD8, 0x01, 0x4D, 0xB0, 0x01};
    int pc = 0x100;
    private int sp = 0xFFFE;
    private boolean enabled, enableSoon, halted, stuck, repeats;

    Sm83(Bus bus) { this.bus = bus; }

    boolean isHalted() { return halted; }

    /** What the start of the console leaves in B, C, D, E, H, L, F and A. */
    void begin(int... values) { System.arraycopy(values, 0, r, 0, r.length); }

    int register(int number) { return r[number]; }

    int stackPointer() { return sp; }

    void state(State s) {
        s.of(r);
        pc = s.of(pc);
        sp = s.of(sp);
        enabled = s.of(enabled);
        enableSoon = s.of(enableSoon);
        halted = s.of(halted);
        stuck = s.of(stuck);
        repeats = s.of(repeats);
    }

    boolean isSane() {
        for (int each : r) {
            if (each < 0 || each > 0xFF) {
                return false;
            }
        }
        return (r[6] & 0x0F) == 0 && pc >= 0 && pc <= 0xFFFF && sp >= 0 && sp <= 0xFFFF;
    }

    private int fetch() {
        int value = bus.read(pc);
        if (repeats) {
            repeats = false;  // a fault of the real one: HALT with interrupts off reads the next byte twice
        } else {
            pc = pc + 1 & 0xFFFF;
        }
        return value;
    }

    private int fetchWord() {
        int low = fetch();
        return fetch() << 8 | low;
    }

    private int pair(int number) { return number == 3 ? sp : r[number * 2] << 8 | r[number * 2 + 1]; }

    private void pair(int number, int value) {
        if (number == 3) {
            sp = value & 0xFFFF;
        } else {
            r[number * 2] = value >> 8 & 0xFF;
            r[number * 2 + 1] = value & 0xFF;
        }
    }

    private int hl() { return r[4] << 8 | r[5]; }

    private int get(int number) { return number == 6 ? bus.read(hl()) : r[number]; }

    private void set(int number, int value) {
        if (number == 6) {
            bus.write(hl(), value);
        } else {
            r[number] = value;
        }
    }

    private void push(int value) {
        sp = sp - 1 & 0xFFFF;
        bus.write(sp, value >> 8 & 0xFF);
        sp = sp - 1 & 0xFFFF;
        bus.write(sp, value & 0xFF);
    }

    private int pop() {
        int low = bus.read(sp);
        sp = sp + 1 & 0xFFFF;
        int value = bus.read(sp) << 8 | low;
        sp = sp + 1 & 0xFFFF;
        return value;
    }

    private boolean condition(int number) {
        boolean set = (r[6] & (number < 2 ? Z : C)) != 0;
        return (number & 1) != 0 ? set : !set;
    }

    private void interrupt() {
        bus.idle();
        bus.idle();
        enabled = false;
        sp = sp - 1 & 0xFFFF;
        bus.write(sp, pc >> 8);
        int which = bus.pending();  // pushing the address may have changed what is allowed
        sp = sp - 1 & 0xFFFF;
        bus.write(sp, pc & 0xFF);
        if (which == 0) {
            pc = 0;
        } else {
            int bit = Integer.numberOfTrailingZeros(which);
            bus.acknowledge(1 << bit);
            pc = 0x40 + bit * 8;
        }
        bus.idle();
    }

    void step() {
        if (stuck) {
            bus.idle();
            return;
        }
        if (halted) {
            if (bus.pending() == 0) {
                bus.idle();
                return;
            }
            halted = false;
        }
        if (enabled && bus.pending() != 0) {
            interrupt();
            return;
        }
        if (enableSoon) {
            enableSoon = false;
            enabled = true;
        }
        execute(fetch());
    }

    private void execute(int code) {
        int x = code >> 6, y = code >> 3 & 7, z = code & 7;
        switch (x) {
            case 0 -> low(code, y, z);
            case 1 -> {
                if (code == 0x76) {
                    if (!enabled && bus.pending() != 0) {
                        repeats = true;
                    } else {
                        halted = true;
                    }
                } else {
                    set(y, get(z));
                }
            }
            case 2 -> calculate(y, get(z));
            default -> high(code, y, z);
        }
    }

    private void low(int code, int y, int z) {
        switch (z) {
            case 0 -> {
                switch (y) {
                    case 0 -> { }
                    case 1 -> {
                        int to = fetchWord();
                        bus.write(to, sp & 0xFF);
                        bus.write(to + 1 & 0xFFFF, sp >> 8);
                    }
                    case 2 -> {  // STOP
                        fetch();
                        bus.stop();
                    }
                    default -> {
                        int way = (byte) fetch();
                        if (y == 3 || condition(y - 4)) {
                            bus.idle();
                            pc = pc + way & 0xFFFF;
                        }
                    }
                }
            }
            case 1 -> {
                if ((y & 1) == 0) {
                    pair(y >> 1, fetchWord());
                } else {
                    int a = hl(), b = pair(y >> 1), sum = a + b;
                    r[6] = r[6] & Z | ((a & 0xFFF) + (b & 0xFFF) > 0xFFF ? H : 0) | (sum > 0xFFFF ? C : 0);
                    pair(2, sum);
                    bus.idle();
                }
            }
            case 2 -> {
                int at = y < 4 ? pair(y >> 1) : hl();
                if ((y & 1) == 0) {
                    bus.write(at, r[7]);
                } else {
                    r[7] = bus.read(at);
                }
                if (y >= 4) {
                    pair(2, at + (y < 6 ? 1 : -1));
                }
            }
            case 3 -> {
                pair(y >> 1, pair(y >> 1) + ((y & 1) == 0 ? 1 : -1));
                bus.idle();
            }
            case 4 -> {
                int value = get(y) + 1 & 0xFF;
                r[6] = r[6] & C | (value == 0 ? Z : 0) | ((value & 0xF) == 0 ? H : 0);
                set(y, value);
            }
            case 5 -> {
                int value = get(y) - 1 & 0xFF;
                r[6] = r[6] & C | N | (value == 0 ? Z : 0) | ((value & 0xF) == 0xF ? H : 0);
                set(y, value);
            }
            case 6 -> set(y, fetch());
            default -> {
                switch (y) {
                    case 0, 1, 2, 3 -> {
                        r[7] = shift(y, r[7]);
                        r[6] &= C;
                    }
                    case 4 -> decimal();
                    case 5 -> {
                        r[7] ^= 0xFF;
                        r[6] |= N | H;
                    }
                    case 6 -> r[6] = r[6] & Z | C;
                    default -> r[6] = r[6] & (Z | C) ^ C;
                }
            }
        }
    }

    private void decimal() {
        int a = r[7], correction = 0;
        boolean carry = (r[6] & C) != 0;
        if ((r[6] & H) != 0 || (r[6] & N) == 0 && (a & 0xF) > 9) {
            correction = 6;
        }
        if (carry || (r[6] & N) == 0 && a > 0x99) {
            correction |= 0x60;
            carry = true;
        }
        a = a + ((r[6] & N) != 0 ? -correction : correction) & 0xFF;
        r[7] = a;
        r[6] = r[6] & N | (a == 0 ? Z : 0) | (carry ? C : 0);
    }

    private void high(int code, int y, int z) {
        switch (z) {
            case 0 -> {
                switch (y) {
                    case 4 -> bus.write(0xFF00 | fetch(), r[7]);
                    case 6 -> r[7] = bus.read(0xFF00 | fetch());
                    case 5 -> {
                        int sum = spPlus();
                        bus.idle();
                        bus.idle();
                        sp = sum;
                    }
                    case 7 -> {
                        pair(2, spPlus());
                        bus.idle();
                    }
                    default -> {
                        bus.idle();
                        if (condition(y)) {
                            pc = pop();
                            bus.idle();
                        }
                    }
                }
            }
            case 1 -> {
                if ((y & 1) == 0) {
                    int value = pop();
                    if (y == 6) {
                        r[7] = value >> 8;
                        r[6] = value & 0xF0;
                    } else {
                        pair(y >> 1, value);
                    }
                } else if (y == 5) {
                    pc = hl();
                } else if (y == 7) {
                    sp = hl();
                    bus.idle();
                } else {
                    pc = pop();
                    bus.idle();
                    enabled |= y == 3;
                }
            }
            case 2 -> {
                switch (y) {
                    case 4 -> bus.write(0xFF00 | r[1], r[7]);
                    case 5 -> bus.write(fetchWord(), r[7]);
                    case 6 -> r[7] = bus.read(0xFF00 | r[1]);
                    case 7 -> r[7] = bus.read(fetchWord());
                    default -> jump(condition(y));
                }
            }
            case 3 -> {
                switch (y) {
                    case 0 -> jump(true);
                    case 1 -> bits(fetch());
                    case 6 -> enabled = enableSoon = false;
                    case 7 -> enableSoon = true;
                    default -> stuck = true;
                }
            }
            case 4 -> {
                if (y < 4) {
                    call(condition(y));
                } else {
                    stuck = true;
                }
            }
            case 5 -> {
                if ((y & 1) == 0) {
                    bus.idle();
                    push(y == 6 ? r[7] << 8 | r[6] : pair(y >> 1));
                } else if (y == 1) {
                    call(true);
                } else {
                    stuck = true;
                }
            }
            case 6 -> calculate(y, fetch());
            default -> {
                bus.idle();
                push(pc);
                pc = code & 0x38;
            }
        }
    }

    private int spPlus() {
        int way = fetch();
        r[6] = ((sp & 0xF) + (way & 0xF) > 0xF ? H : 0) | ((sp & 0xFF) + way > 0xFF ? C : 0);
        return sp + (byte) way & 0xFFFF;
    }

    private void jump(boolean really) {
        int to = fetchWord();
        if (really) {
            bus.idle();
            pc = to;
        }
    }

    private void call(boolean really) {
        int to = fetchWord();
        if (really) {
            bus.idle();
            push(pc);
            pc = to;
        }
    }

    private void calculate(int kind, int value) {
        int a = r[7], carry = (r[6] & C) != 0 && (kind == 1 || kind == 3) ? 1 : 0, result;
        switch (kind) {
            case 0, 1 -> {
                result = a + value + carry;
                r[6] = ((a & 0xF) + (value & 0xF) + carry > 0xF ? H : 0) | (result > 0xFF ? C : 0);
            }
            case 2, 3, 7 -> {
                result = a - value - carry;
                r[6] = N | ((a & 0xF) - (value & 0xF) - carry < 0 ? H : 0) | (result < 0 ? C : 0);
            }
            case 4 -> {
                result = a & value;
                r[6] = H;
            }
            case 5 -> {
                result = a ^ value;
                r[6] = 0;
            }
            default -> {
                result = a | value;
                r[6] = 0;
            }
        }
        result &= 0xFF;
        r[6] |= result == 0 ? Z : 0;
        if (kind != 7) {
            r[7] = result;
        }
    }

    /** RLC, RRC, RL, RR, SLA, SRA, SWAP, SRL. */
    private int shift(int kind, int value) {
        int old = (r[6] & C) != 0 ? 1 : 0;
        int result = switch (kind) {
            case 0 -> value << 1 | value >> 7;
            case 1 -> value >> 1 | value << 7;
            case 2 -> value << 1 | old;
            case 3 -> value >> 1 | old << 7;
            case 4 -> value << 1;
            case 5 -> value >> 1 | value & 0x80;
            case 6 -> value << 4 | value >> 4;
            default -> value >> 1;
        } & 0xFF;
        boolean carry = kind != 6 && ((kind & 1) == 0 ? value & 0x80 : value & 1) != 0;
        r[6] = (result == 0 ? Z : 0) | (carry ? C : 0);
        return result;
    }

    private void bits(int code) {
        int y = code >> 3 & 7, z = code & 7, value = get(z);
        switch (code >> 6) {
            case 0 -> set(z, shift(y, value));
            case 1 -> r[6] = r[6] & C | H | ((value >> y & 1) == 0 ? Z : 0);
            case 2 -> set(z, value & ~(1 << y));
            default -> set(z, value | 1 << y);
        }
    }
}
