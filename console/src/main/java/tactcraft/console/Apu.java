package tactcraft.console;

/** Makes the sound: two rectangles, a triangle, noise and recordings. */
final class Apu {
    static final int RATE = 48000, CLOCK = 1_789_773;
    private static final int[] LENGTHS = {10, 254, 20, 2, 40, 4, 80, 6, 160, 8, 60, 10, 14, 12, 26, 14, 12, 16, 24, 18, 48, 20, 96, 22, 192, 24, 72, 26, 16, 28, 32, 30};
    private static final int[] NOISE = {4, 8, 16, 32, 64, 96, 128, 160, 202, 254, 380, 508, 762, 1016, 2034, 4068};
    private static final int[] RECORDED = {428, 380, 340, 320, 286, 254, 226, 214, 190, 160, 142, 128, 106, 84, 72, 54};
    private static final int[] DUTY = {0b01000000, 0b01100000, 0b01111000, 0b10011111};
    private static final float[] RECTANGLES = new float[31], OTHERS = new float[203];

    static {
        for (int i = 1; i < 31; i++) {
            RECTANGLES[i] = 95.52F / (8128F / i + 100);
        }
        for (int i = 1; i < 203; i++) {
            OTHERS[i] = 163.67F / (24329F / i + 100);
        }
    }

    /** What the rectangles and the noise have in common, and a bit for the triangle. */
    private static final class Voice {
        final int[] registers = new int[4];
        int length, timer, step, decay, divider, sweep;
        boolean on, start, sweepStart;

        void state(State s) {
            s.of(registers);
            length = s.of(length);
            timer = s.of(timer);
            step = s.of(step);
            decay = s.of(decay);
            divider = s.of(divider);
            sweep = s.of(sweep);
            on = s.of(on);
            start = s.of(start);
            sweepStart = s.of(sweepStart);
        }

        int period() { return registers[2] | (registers[3] & 7) << 8; }

        int volume() { return length == 0 ? 0 : (registers[0] & 0x10) != 0 ? registers[0] & 15 : decay; }

        void quarter() {
            if (start) {
                start = false;
                decay = 15;
                divider = registers[0] & 15;
            } else if (--divider < 0) {
                divider = registers[0] & 15;
                decay = decay > 0 ? decay - 1 : (registers[0] & 0x20) != 0 ? 15 : 0;
            }
        }

        /** @param held the bit that stops the clock */
        void half(int held) {
            if (length > 0 && (registers[0] & held) == 0) {
                length--;
            }
        }

        int target(int one) {
            int period = period(), by = period >> (registers[1] & 7);
            return (registers[1] & 8) != 0 ? Math.max(0, period - by - one) : period + by;
        }

        void sweep(int one) {
            int rate = registers[1] >> 4 & 7, target = target(one);
            if (sweep == 0 && (registers[1] & 0x80) != 0 && (registers[1] & 7) != 0 && period() >= 8 && target < 0x800) {
                registers[2] = target & 0xFF;
                registers[3] = registers[3] & ~7 | target >> 8;
            }
            if (sweep == 0 || sweepStart) {
                sweep = rate;
                sweepStart = false;
            } else {
                sweep--;
            }
        }

        int rectangle(int one) {
            return period() < 8 || (registers[1] & 8) == 0 && target(one) > 0x7FF || (DUTY[registers[0] >> 6] >> 7 - step & 1) == 0 ? 0 : volume();
        }
    }

    interface Memory { int read(int address); }

    private final Memory memory;
    private final Voice first = new Voice(), other = new Voice(), triangle = new Voice(), noise = new Voice();
    private int linear, random = 1;
    // Recordings
    private int control, start, size, at, left, held, bits = 8, shifting, level, timer;
    private boolean empty = true, silent = true, recordingInterrupt;
    // Four or five steps, 60 times each second
    private int mode, time;
    private boolean frameInterrupt;
    private long interruptSince;
    private long clock;
    /** Cycles that the processor has to wait because a recording was read. */
    int waits;
    // Not part of the state: the sound itself
    private final float[] samples = new float[4096];
    private int count, gathered;
    private float sum;
    private double due;
    private float before, after;

    Apu(Memory memory) { this.memory = memory; }

    void state(State s) {
        first.state(s);
        other.state(s);
        triangle.state(s);
        noise.state(s);
        linear = s.of(linear);
        random = s.of(random);
        control = s.of(control);
        start = s.of(start);
        size = s.of(size);
        at = s.of(at);
        left = s.of(left);
        held = s.of(held);
        bits = s.of(bits);
        shifting = s.of(shifting);
        level = s.of(level);
        timer = s.of(timer);
        empty = s.of(empty);
        silent = s.of(silent);
        recordingInterrupt = s.of(recordingInterrupt);
        mode = s.of(mode);
        time = s.of(time);
        frameInterrupt = s.of(frameInterrupt);
        interruptSince = s.of(interruptSince);
        clock = s.of(clock);
        waits = s.of(waits);
    }

    /** Whether a state from elsewhere can be used without leaving any array. */
    boolean isSane() {
        for (Voice voice : new Voice[] {first, other, triangle, noise}) {
            for (int register : voice.registers) {
                if (register < 0 || register > 255) {
                    return false;
                }
            }
            if (voice.length < 0 || voice.length > 254 || voice.decay < 0 || voice.decay > 15 || voice.step < 0 || voice.step > (voice == triangle ? 31 : 7)) {
                return false;
            }
        }
        return level >= 0 && level < 128 && at >= 0 && at < 0x10000 && start >= 0 && start < 0x10000 && left >= 0 && left < 0x1000 && size >= 0 && size < 0x1000
                && control >= 0 && control < 256 && bits > 0 && bits < 9 && time > -5 && time < 37283 && clock >= 0 && clock < 1L << 50 && waits >= 0 && waits < 100;
    }

    /** Whether it asked for the processor before this cycle. */
    boolean interruptsBefore(long cycle) { return recordingInterrupt || frameInterrupt && interruptSince < cycle; }

    private void askNow() {
        if (!frameInterrupt) {
            frameInterrupt = true;
            interruptSince = clock;
        }
    }

    int status() {
        int value = (first.length > 0 ? 1 : 0) | (other.length > 0 ? 2 : 0) | (triangle.length > 0 ? 4 : 0) | (noise.length > 0 ? 8 : 0)
                | (left > 0 ? 16 : 0) | (frameInterrupt ? 64 : 0) | (recordingInterrupt ? 128 : 0);
        frameInterrupt = false;
        return value;
    }

    void reset() {
        write(0x15, 0);
        write(0x17, mode);
    }

    void write(int register, int value) {
        if (register < 0x10) {
            Voice voice = switch (register >> 2) { case 0 -> first; case 1 -> other; case 2 -> triangle; default -> noise; };
            int which = register & 3;
            voice.registers[which] = value;
            if (which == 1) {
                voice.sweepStart = true;
            } else if (which == 3) {
                if (voice.on) {
                    voice.length = LENGTHS[value >> 3];
                }
                voice.start = true;
                if (voice == first || voice == other) {
                    voice.step = 0;
                }
            }
            return;
        }
        switch (register) {
            case 0x10 -> {
                control = value;
                recordingInterrupt &= (value & 0x80) != 0;
            }
            case 0x11 -> level = value & 0x7F;
            case 0x12 -> start = 0xC000 | value << 6;
            case 0x13 -> size = value << 4 | 1;
            case 0x15 -> {
                Voice[] voices = {first, other, triangle, noise};
                for (int i = 0; i < 4; i++) {
                    voices[i].on = (value >> i & 1) != 0;
                    if (!voices[i].on) {
                        voices[i].length = 0;
                    }
                }
                recordingInterrupt = false;
                if ((value & 16) == 0) {
                    left = 0;
                } else if (left == 0) {
                    at = start;
                    left = size;
                    load();
                }
            }
            case 0x17 -> {
                mode = value;
                time = -3 - (int) (clock & 1);
                frameInterrupt &= (value & 0x40) == 0;
                if ((value & 0x80) != 0) {
                    quarter();
                    half();
                }
            }
            default -> { }
        }
    }

    private void load() {
        if (empty && left > 0) {
            held = memory.read(at);
            waits += 4;
            empty = false;
            at = at == 0xFFFF ? 0x8000 : at + 1;
            if (--left == 0) {
                if ((control & 0x40) != 0) {
                    at = start;
                    left = size;
                } else if ((control & 0x80) != 0) {
                    recordingInterrupt = true;
                }
            }
        }
    }

    private void quarter() {
        first.quarter();
        other.quarter();
        noise.quarter();
        if (triangle.start) {
            linear = triangle.registers[0] & 0x7F;
        } else if (linear > 0) {
            linear--;
        }
        if ((triangle.registers[0] & 0x80) == 0) {
            triangle.start = false;
        }
    }

    private void half() {
        first.half(0x20);
        other.half(0x20);
        triangle.half(0x80);
        noise.half(0x20);
        first.sweep(1);
        other.sweep(0);
    }

    void catchUp(long until) {
        while (clock < until) {
            clock++;
            time++;
            switch (time) {
                case 7457, 22371 -> quarter();
                case 14913 -> { quarter(); half(); }
                case 29828, 29830 -> {
                    if ((mode & 0xC0) == 0) {
                        askNow();
                    }
                }
                case 29829 -> {
                    if ((mode & 0x80) == 0) {
                        if ((mode & 0x40) == 0) {
                            askNow();
                        }
                        quarter();
                        half();
                    }
                }
                case 37281 -> { quarter(); half(); }
                default -> { }
            }
            if (time == ((mode & 0x80) == 0 ? 29830 : 37282)) {
                time = 0;
            }
            if (--timer < 0) {
                timer = RECORDED[control & 15] - 1;
                shift();
            }
            sound();
        }
    }

    private void shift() {
        if (!silent) {
            int to = level + ((shifting & 1) != 0 ? 2 : -2);
            level = to < 0 || to > 127 ? level : to;
            shifting >>= 1;
        }
        if (--bits == 0) {
            bits = 8;
            silent = empty;
            if (!empty) {
                shifting = held;
                empty = true;
                load();
            }
        }
    }

    private void sound() {
        if ((clock & 1) == 0) {
            if (--first.timer < 0) {
                first.timer = first.period();
                first.step = first.step + 1 & 7;
            }
            if (--other.timer < 0) {
                other.timer = other.period();
                other.step = other.step + 1 & 7;
            }
        }
        if (--triangle.timer < 0) {
            triangle.timer = triangle.period();
            if (triangle.length > 0 && linear > 0 && triangle.period() > 1) {
                triangle.step = triangle.step + 1 & 31;
            }
        }
        if (--noise.timer < 0) {
            noise.timer = NOISE[noise.registers[2] & 15] - 1;
            int bit = (random ^ random >> ((noise.registers[2] & 0x80) != 0 ? 6 : 1)) & 1;
            random = random >> 1 | bit << 14;
        }
        int up = triangle.step < 16 ? 15 - triangle.step : triangle.step - 16;
        sum += RECTANGLES[first.rectangle(1) + other.rectangle(0)] + OTHERS[3 * up + 2 * ((random & 1) == 0 ? noise.volume() : 0) + level];
        gathered++;
        due += RATE;
        if (due >= CLOCK) {
            due -= CLOCK;
            float value = sum / gathered;
            sum = 0;
            gathered = 0;
            after = value - before + 0.996F * after;  // no constant voltage
            before = value;
            if (count < samples.length) {
                samples[count++] = after;
            }
        }
    }

    /** What has sounded since the last time, from -1 to 1. */
    float[] take() {
        float[] taken = java.util.Arrays.copyOf(samples, count);
        count = 0;
        return taken;
    }
}
