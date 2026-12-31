package tactcraft.emulator;

/**
 * The synthesizer of the AdLib and its followers, a Yamaha YM3812: nine voices of two operators each, or six and five
 * drums. Written after its published behaviour. The machine only notes what programs write into the registers; whoever
 * wants to hear it, feeds the writes to this class. Not thread-safe.
 */
public final class FmSynth {
    /** Samples per second of the real chip. */
    public static final int RATE = 49_716;
    private static final int OPERATORS = 18, SILENT = 511;
    private static final int[] MULTIPLES = {1, 2, 4, 6, 8, 10, 12, 14, 16, 18, 20, 20, 24, 24, 30, 30};
    private static final int[] KEY_SCALE = {0, 32, 40, 45, 48, 51, 53, 55, 56, 58, 59, 60, 61, 62, 63, 64}, KEY_SHIFT = {31, 1, 2, 0};
    private static final int[] LOG_SINE = new int[256], POWER = new int[256];

    static {
        for (int i = 0; i < 256; i++) {
            LOG_SINE[i] = (int) Math.round(-Math.log(Math.sin((i + 0.5) * Math.PI / 512)) / Math.log(2) * 256);
            POWER[i] = (int) Math.round((Math.pow(2, (255 - i) / 256.0)) * 1024);
        }
    }

    private enum Stage { ATTACK, DECAY, SUSTAIN, RELEASE }

    private static final class Operator {
        boolean tremolo, vibrato, sustained, scaleRate;
        int multiple = 1, keyScale, volume, attack, decay, sustain, release, wave;
        Stage stage = Stage.RELEASE;
        boolean key, drumKey;
        int envelope = SILENT, phase, out, before;
        double steps;
    }

    private final int[] registers = new int[256];
    private final Operator[] operators = new Operator[OPERATORS];
    private int clock, noise = 1, tremolo;

    public FmSynth() {
        for (int i = 0; i < OPERATORS; i++) {
            operators[i] = new Operator();
        }
    }

    /** The operator that a register belongs to, or -1. */
    private static int operator(int register) {
        int offset = register & 0x1F;
        return offset >= 0x16 || (offset & 7) >= 6 ? -1 : (offset >> 3) * 6 + (offset & 7);
    }

    private static int first(int channel) { return channel / 3 * 6 + channel % 3; }

    public void write(int register, int value) {
        registers[register] = value;
        int index = operator(register);
        switch (register >> 4) {
            case 0x2, 0x3 -> {
                if (index >= 0) {
                    Operator o = operators[index];
                    o.tremolo = (value & 0x80) != 0;
                    o.vibrato = (value & 0x40) != 0;
                    o.sustained = (value & 0x20) != 0;
                    o.scaleRate = (value & 0x10) != 0;
                    o.multiple = MULTIPLES[value & 15];
                }
            }
            case 0x4, 0x5 -> {
                if (index >= 0) {
                    operators[index].keyScale = value >> 6;
                    operators[index].volume = value & 63;
                }
            }
            case 0x6, 0x7 -> {
                if (index >= 0) {
                    operators[index].attack = value >> 4;
                    operators[index].decay = value & 15;
                }
            }
            case 0x8, 0x9 -> {
                if (index >= 0) {
                    operators[index].sustain = value >> 4 == 15 ? 31 : value >> 4;
                    operators[index].release = value & 15;
                }
            }
            case 0xB -> {
                if (register == 0xBD) {
                    setDrums(value);
                } else if ((register & 15) < 9) {
                    int o = first(register & 15);
                    setKey(operators[o], (value & 0x20) != 0, operators[o].drumKey);
                    setKey(operators[o + 3], (value & 0x20) != 0, operators[o + 3].drumKey);
                }
            }
            case 0xE, 0xF -> {
                if (index >= 0) {
                    operators[index].wave = value & 3;
                }
            }
            default -> { }
        }
    }

    private void setDrums(int value) {
        boolean on = (value & 0x20) != 0;
        drumKey(12, on && (value & 0x10) != 0);   // bass drum: both
        drumKey(15, on && (value & 0x10) != 0);
        drumKey(16, on && (value & 0x08) != 0);   // snare
        drumKey(14, on && (value & 0x04) != 0);   // tom-tom
        drumKey(17, on && (value & 0x02) != 0);   // cymbal
        drumKey(13, on && (value & 0x01) != 0);   // hi-hat
    }

    private void drumKey(int index, boolean on) { setKey(operators[index], operators[index].key, on); }

    private static void setKey(Operator o, boolean key, boolean drumKey) {
        boolean before = o.key || o.drumKey, after = key || drumKey;
        o.key = key;
        o.drumKey = drumKey;
        if (after && !before) {
            o.stage = Stage.ATTACK;
            o.phase = 0;
            o.steps = 0;
        } else if (!after && before) {
            o.stage = Stage.RELEASE;
        }
    }

    /** Whether nothing is to be heard until the next write. */
    public boolean isSilent() {
        for (Operator o : operators) {
            if (o.envelope < SILENT || o.stage == Stage.ATTACK) {
                return false;
            }
        }
        return true;
    }

    /** The next sample, from -1 to 1. */
    public float next() {
        clock++;
        if ((clock & 63) == 0) {
            tremolo = (tremolo + 1) % 210;
        }
        boolean drums = (registers[0xBD] & 0x20) != 0;
        for (int channel = 0; channel < 9; channel++) {
            advance(channel);
        }
        int sum = 0;
        for (int channel = 0; channel < (drums ? 7 : 9); channel++) {
            Operator modulator = operators[first(channel)], carrier = operators[first(channel) + 3];
            int control = registers[0xC0 + channel], feedback = control >> 1 & 7;
            int bend = feedback == 0 ? 0 : modulator.out + modulator.before >> 9 - feedback;
            modulator.before = modulator.out;
            modulator.out = wave(modulator, channel, (modulator.phase >> 9) + bend);
            boolean parallel = (control & 1) != 0;
            carrier.out = wave(carrier, channel, (carrier.phase >> 9) + (parallel ? 0 : modulator.out));
            if (drums && channel == 6) {
                sum += 2 * carrier.out;
            } else {
                sum += carrier.out + (parallel ? modulator.out : 0);
            }
        }
        if (drums) {
            sum += 2 * drums();
        }
        int bit = (noise >> 14 ^ noise) & 1;
        noise = noise >> 1 | bit << 22;
        return Math.clamp(sum, -32768, 32767) / 32768F;
    }

    private int drums() {
        int hat = operators[13].phase >> 9, cymbal = operators[17].phase >> 9, random = noise & 1;
        int mixed = (hat >> 2 ^ hat >> 7 | hat >> 3 ^ cymbal >> 5 | cymbal >> 3 ^ cymbal >> 5) & 1;
        int body = hat >> 8 & 1;
        return wave(operators[13], 7, mixed << 9 | (mixed != random ? 0xD0 : 0x34))
                + wave(operators[16], 7, body << 9 | (body ^ random) << 8)
                + wave(operators[14], 8, operators[14].phase >> 9)
                + wave(operators[17], 8, mixed << 9 | 0x80);
    }

    private void advance(int channel) {
        int number = registers[0xA0 + channel] | (registers[0xB0 + channel] & 3) << 8, block = registers[0xB0 + channel] >> 2 & 7;
        int code = block << 1 | number >> ((registers[8] & 0x40) != 0 ? 8 : 9) & 1;
        for (int i = 0; i < 2; i++) {
            Operator o = operators[first(channel) + 3 * i];
            int pitch = number;
            if (o.vibrato) {
                int position = clock >> 10 & 7, range = (position & 3) == 0 ? 0 : (number >> 7 & 7) >> (position & 1);
                range >>= (registers[0xBD] & 0x40) != 0 ? 0 : 1;
                pitch += position >= 4 ? -range : range;
            }
            o.phase = o.phase + ((pitch << block >> 1) * o.multiple >> 1) & 0x7FFFF;
            shape(o, o.scaleRate ? code : code >> 2);
        }
    }

    /** Moves the envelope by one sample. 0 is loud, one step is 0.1875 dB. */
    private static void shape(Operator o, int scale) {
        if (o.stage == Stage.DECAY && o.envelope >> 4 >= o.sustain) {
            o.stage = Stage.SUSTAIN;
        }
        int rate = switch (o.stage) {
            case ATTACK -> o.attack;
            case DECAY -> o.decay;
            case SUSTAIN -> o.sustained ? 0 : o.release;
            case RELEASE -> o.release;
        };
        if (rate == 0 || o.stage != Stage.ATTACK && o.envelope >= SILENT) {
            return;
        }
        int speed = Math.min(63, rate * 4 + scale);
        if (o.stage == Stage.ATTACK && speed >= 60) {
            o.envelope = 0;
        } else {
            o.steps += Math.scalb((4 + (speed & 3)) / 8.0, (speed >> 2) - 12);
            int count = (int) o.steps;
            o.steps -= count;
            if (o.stage == Stage.ATTACK) {
                for (; count > 0 && o.envelope > 0; count--) {
                    o.envelope += ~o.envelope >> 3;
                }
            } else {
                o.envelope = Math.min(SILENT, o.envelope + count);
            }
        }
        if (o.stage == Stage.ATTACK && o.envelope <= 0) {
            o.envelope = 0;
            o.stage = Stage.DECAY;
        }
    }

    private int wave(Operator o, int channel, int phase) {
        if (o.envelope >= SILENT) {
            return 0;
        }
        phase &= 0x3FF;
        boolean negative = (phase & 0x200) != 0;
        if (negative && o.wave == 1 || (phase & 0x100) != 0 && o.wave == 3) {
            return 0;
        }
        int level = LOG_SINE[(phase & 0x100) != 0 ? 0xFF - (phase & 0xFF) : phase & 0xFF];
        int number = registers[0xA0 + channel] | (registers[0xB0 + channel] & 3) << 8, block = registers[0xB0 + channel] >> 2 & 7;
        int quieter = o.keyScale == 0 ? 0 : Math.max(0, (KEY_SCALE[number >> 6] << 2) - (8 - block << 5)) >> KEY_SHIFT[o.keyScale];
        int envelope = o.envelope + (o.volume << 2) + quieter;
        if (o.tremolo) {
            envelope += (tremolo < 105 ? tremolo : 210 - tremolo) >> ((registers[0xBD] & 0x80) != 0 ? 2 : 4);
        }
        level += Math.min(SILENT, envelope) << 3;
        int out = POWER[level & 0xFF] << 1 >> (level >> 8);
        return negative && o.wave == 0 ? -out : out;
    }
}
