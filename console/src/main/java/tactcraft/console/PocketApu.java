package tactcraft.console;

/** The sound of the pocket console: two rectangles, a wave that the game draws, and noise. */
final class PocketApu {
    static final int RATE = Apu.RATE, CLOCK = 1 << 22;
    private static final int[] UNUSED = {0x80, 0x3F, 0, 0xFF, 0xBF, 0xFF, 0x3F, 0, 0xFF, 0xBF, 0x7F, 0xFF, 0x9F, 0xFF, 0xBF, 0xFF, 0xFF, 0, 0, 0xBF, 0, 0, 0x70};
    private static final int[] DUTY = {0b00000001, 0b10000001, 0b10000111, 0b01111110};
    private static final int WAVE = 2, NOISE = 3;

    /** FF10 to FF26, then the wave in FF30 to FF3F. */
    private final int[] registers = new int[0x30];
    private final int[] length = new int[4], timer = {4, 4, 4, 8}, step = new int[4], volume = new int[4], divider = new int[4];
    private final boolean[] on = new boolean[4];
    private int sweepTimer, sweepPeriod, shift = 0x7FFF, sequence, waveByte, rest;
    private boolean power = true, sweeping, swept;

    private final float[] samples = new float[RATE / 4];
    private int count;
    private float sum, level;
    private int summed;

    PocketApu() {
        int[] start = {0x80, 0xBF, 0xF3, 0xFF, 0xBF, 0, 0x3F, 0, 0xFF, 0xBF, 0x7F, 0xFF, 0x9F, 0xFF, 0xBF, 0, 0xFF, 0, 0, 0xBF, 0x77, 0xF3, 0x80};
        System.arraycopy(start, 0, registers, 0, start.length);
    }

    void state(State s) {
        s.of(registers);
        s.of(length);
        s.of(timer);
        s.of(step);
        s.of(volume);
        s.of(divider);
        for (int i = 0; i < 4; i++) {
            on[i] = s.of(on[i]);
        }
        sweepTimer = s.of(sweepTimer);
        sweepPeriod = s.of(sweepPeriod);
        shift = s.of(shift);
        sequence = s.of(sequence);
        waveByte = s.of(waveByte);
        rest = s.of(rest);
        power = s.of(power);
        sweeping = s.of(sweeping);
        swept = s.of(swept);
    }

    boolean isSane() {
        for (int each : registers) {
            if (each >>> 8 != 0) {
                return false;
            }
        }
        for (int i = 0; i < 4; i++) {
            if (length[i] < 0 || length[i] > 256 || timer[i] < 0 || timer[i] > 1 << 22 || step[i] < 0 || step[i] > 31 || volume[i] < 0 || volume[i] > 15
                    || divider[i] < 0 || divider[i] > 8) {
                return false;
            }
        }
        return sweepTimer >= 0 && sweepTimer <= 8 && sweepPeriod >= 0 && sweepPeriod < 2048 && shift >>> 15 == 0 && sequence >= 0 && sequence < 8
                && waveByte >>> 8 == 0 && rest >= 0 && rest < CLOCK;
    }

    private int frequency(int voice) { return registers[voice * 5 + 3] | (registers[voice * 5 + 4] & 7) << 8; }

    private boolean hasDac(int voice) { return voice == WAVE ? (registers[10] & 0x80) != 0 : (registers[voice * 5 + 2] & 0xF8) != 0; }

    int read(int address) {
        if (address >= 0x20) {
            return on[WAVE] ? waveByte : registers[address];
        }
        if (address == 0x16) {
            int value = power ? 0xF0 : 0x70;
            for (int i = 0; i < 4; i++) {
                value |= on[i] ? 1 << i : 0;
            }
            return value;
        }
        return address < 0x16 ? registers[address] | UNUSED[address] : 0xFF;
    }

    /** @param odd whether the next step of the sequence does not count lengths */
    void write(int address, int value) {
        if (address >= 0x20) {
            if (!on[WAVE]) {
                registers[address] = value;
            }
            return;
        }
        if (address == 0x16) {
            boolean now = (value & 0x80) != 0;
            if (power && !now) {
                java.util.Arrays.fill(registers, 0, 0x16, 0);
                java.util.Arrays.fill(on, false);
            } else if (!power && now) {
                sequence = 0;
                java.util.Arrays.fill(step, 0);
            }
            power = now;
            return;
        }
        if (address > 0x16) {
            return;
        }
        int voice = address / 5, part = address % 5;
        if (!power) {
            if (part == 1 && address < 20) {
                length[voice] = voice == WAVE ? 256 - value : 64 - (value & 0x3F);
            }
            return;
        }
        int before = registers[address];
        registers[address] = value;
        if (address >= 20) {
            return;
        }
        switch (part) {
            case 0 -> {
                if (address == 0 && swept && (before & 8) != 0 && (value & 8) == 0) {
                    on[0] = false;
                }
                on[voice] &= voice != WAVE || (value & 0x80) != 0;
            }
            case 1 -> length[voice] = voice == WAVE ? 256 - value : 64 - (value & 0x3F);
            case 2 -> on[voice] &= hasDac(voice);
            case 4 -> {
                boolean odd = (sequence & 1) != 0;
                if (odd && (before & 0x40) == 0 && (value & 0x40) != 0 && length[voice] > 0 && --length[voice] == 0 && (value & 0x80) == 0) {
                    on[voice] = false;
                }
                if ((value & 0x80) != 0) {
                    start(voice, odd && (value & 0x40) != 0);
                }
            }
            default -> { }
        }
    }

    private void start(int voice, boolean shorter) {
        on[voice] = hasDac(voice);
        if (length[voice] == 0) {
            length[voice] = (voice == WAVE ? 256 : 64) - (shorter ? 1 : 0);
        }
        timer[voice] = period(voice);
        if (voice == WAVE) {
            step[WAVE] = 0;
            timer[WAVE] += 6;
            return;
        }
        volume[voice] = registers[voice * 5 + 2] >> 4;
        divider[voice] = pace(registers[voice * 5 + 2] & 7);
        if (voice == NOISE) {
            shift = 0x7FFF;
        } else if (voice == 0) {
            sweepPeriod = frequency(0);
            swept = false;
            sweepTimer = pace(registers[0] >> 4 & 7);
            sweeping = (registers[0] & 0x77) != 0;
            if ((registers[0] & 7) != 0) {
                sweep();
            }
        }
    }

    private static int pace(int value) { return value == 0 ? 8 : value; }

    private int period(int voice) {
        if (voice == NOISE) {
            int ratio = registers[18] & 7, shift = registers[18] >> 4;
            return (ratio == 0 ? 8 : ratio * 16) << shift;
        }
        return (2048 - frequency(voice)) * (voice == WAVE ? 2 : 4);
    }

    private int sweep() {
        int change = sweepPeriod >> (registers[0] & 7);
        swept |= (registers[0] & 8) != 0;
        int next = (registers[0] & 8) != 0 ? sweepPeriod - change : sweepPeriod + change;
        if (next > 2047) {
            on[0] = false;
        }
        return next;
    }

    /** 512 times a second, driven by the timer of the console. */
    void sequence() {
        if (!power) {
            return;
        }
        if ((sequence & 1) == 0) {
            for (int i = 0; i < 4; i++) {
                if ((registers[i * 5 + 4] & 0x40) != 0 && length[i] > 0 && --length[i] == 0) {
                    on[i] = false;
                }
            }
        }
        if ((sequence & 3) == 2 && --sweepTimer <= 0) {
            int pace = registers[0] >> 4 & 7;
            sweepTimer = pace(pace);
            if (sweeping && pace != 0) {
                int next = sweep();
                if (next <= 2047 && (registers[0] & 7) != 0) {
                    sweepPeriod = next;
                    registers[3] = next & 0xFF;
                    registers[4] = registers[4] & 0xF8 | next >> 8;
                    sweep();
                }
            }
        }
        if (sequence == 7) {
            for (int i = 0; i < 4; i++) {
                int envelope = registers[i * 5 + 2];
                if (i != WAVE && (envelope & 7) != 0 && --divider[i] <= 0) {
                    divider[i] = envelope & 7;
                    volume[i] = Math.clamp(volume[i] + ((envelope & 8) != 0 ? 1 : -1), 0, 15);
                }
            }
        }
        sequence = sequence + 1 & 7;
    }

    /** Four clocks. */
    void step() {
        for (int i = 0; i < 4; i++) {
            if (!on[i]) {
                continue;
            }
            timer[i] -= 4;
            while (timer[i] <= 0) {
                timer[i] += period(i);
                if (i == NOISE) {
                    if (registers[18] >> 4 < 14) {
                        int bit = (shift ^ shift >> 1) & 1;
                        shift = shift >> 1 | bit << 14;
                        if ((registers[18] & 8) != 0) {
                            shift = shift & ~0x40 | bit << 6;
                        }
                    }
                } else if (i == WAVE) {
                    step[WAVE] = step[WAVE] + 1 & 31;
                    waveByte = registers[0x20 + (step[WAVE] >> 1)];
                } else {
                    step[i] = step[i] + 1 & 7;
                }
            }
        }
        sum += mix();
        summed++;
        rest += RATE * 4;
        if (rest >= CLOCK) {
            rest -= CLOCK;
            float now = sum / summed;
            sum = summed = 0;
            level += (now - level) * 0.004F;  // a speaker plays no steady level
            if (count < samples.length) {
                samples[count++] = now - level;
            }
        }
    }

    private float mix() {
        if (!power) {
            return 0;
        }
        int panning = registers[21];
        float left = 0, right = 0;
        for (int i = 0; i < 4; i++) {
            if (!hasDac(i)) {
                continue;
            }
            int value = !on[i] ? 0 : switch (i) {
                case WAVE -> {
                    int shift = registers[12] >> 5 & 3;
                    yield shift == 0 ? 0 : (waveByte >> ((step[WAVE] & 1) == 0 ? 4 : 0) & 15) >> shift - 1;
                }
                case NOISE -> (shift & 1) == 0 ? volume[NOISE] : 0;
                default -> (DUTY[registers[i * 5 + 1] >> 6] >> 7 - step[i] & 1) * volume[i];
            };
            float strength = value / 7.5F - 1;
            left += (panning >> 4 + i & 1) * strength;
            right += (panning >> i & 1) * strength;
        }
        int master = registers[20];
        return (left * ((master >> 4 & 7) + 1) + right * ((master & 7) + 1)) / 64;
    }

    float[] take() {
        float[] taken = java.util.Arrays.copyOf(samples, count);
        count = 0;
        return taken;
    }
}
