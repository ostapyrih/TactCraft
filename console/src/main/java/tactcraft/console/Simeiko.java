package tactcraft.console;

import java.util.zip.CRC32;

/**
 * The 8-bit console with a cartridge in it. Two of them with the same cartridge, the same state and the same buttons do
 * the same forever; that is how everybody at a television sees the same game.
 */
public final class Simeiko {
    public static final int WIDTH = Ppu.WIDTH, HEIGHT = Ppu.HEIGHT, SOUND_RATE = Apu.RATE;
    /** Pictures in a second: a bit more than 60 in a real one. */
    public static final int FRAMES = 60;
    /** Buttons of a gamepad. */
    public static final int A = 1, B = 2, SELECT = 4, START = 8, UP = 16, DOWN = 32, LEFT = 64, RIGHT = 128;
    private static final int STATE_VERSION = 1;

    private final Mapper mapper;
    private final Ppu ppu;
    private final Apu apu;
    private final Cpu6502 cpu;
    private final byte[] ram = new byte[0x800];
    private final int[] buttons = new int[2], shifting = new int[2];
    private boolean strobe;
    private long cycles;
    private int bus;
    private final long romId;

    public Simeiko(Rom rom) {
        romId = rom.id();
        mapper = Mapper.of(rom);
        ppu = new Ppu(mapper);
        apu = new Apu(address -> mapper.program[mapper.programAt[address >> 13 & 3] + (address & 0x1FFF)] & 0xFF);
        cpu = new Cpu6502(new Cpu6502.Bus() {
            @Override
            public int read(int address) { return Simeiko.this.read(address); }

            @Override
            public void write(int address, int value) { Simeiko.this.write(address, value); }

            @Override
            public void idle() { cycles++; }
        });
        cpu.reset();
    }

    Cpu6502 cpu() { return cpu; }

    long cycles() { return cycles; }

    /** For tests: what the processor would read, without any effect. */
    int look(int address) {
        return (address < 0x2000 ? ram[address & 0x7FF] : address >= 0x8000 ? mapper.program[mapper.programAt[address >> 13 & 3] + (address & 0x1FFF)]
                : address >= 0x6000 ? mapper.ram[address & 0x1FFF] : 0) & 0xFF;
    }

    /** For tests: which tile the background has there. */
    public int tile(int x, int y) { return ppu.tile(x, y); }

    private int read(int address) {
        cycles++;
        if (address < 0x2000) {
            return bus = ram[address & 0x7FF] & 0xFF;
        }
        if (address >= 0x8000) {
            return bus = mapper.program[mapper.programAt[address >> 13 & 3] + (address & 0x1FFF)] & 0xFF;
        }
        if (address >= 0x6000) {
            return bus = mapper.ram[address & 0x1FFF] & 0xFF;
        }
        if (address < 0x4000) {
            ppu.catchUp(cycles * 3);
            return bus = ppu.read(address & 7);
        }
        if (address == 0x4015) {
            apu.catchUp(cycles);
            return apu.status() | bus & 0x20;
        }
        if (address == 0x4016 || address == 0x4017) {
            int pad = address & 1;
            if (strobe) {
                shifting[pad] = buttons[pad];
            }
            int value = shifting[pad] & 1;
            shifting[pad] = shifting[pad] >> 1 | 0x80;
            return bus = value | 0x40;
        }
        return bus;
    }

    private void write(int address, int value) {
        cycles++;
        bus = value;
        if (address < 0x2000) {
            ram[address & 0x7FF] = (byte) value;
        } else if (address >= 0x8000) {
            ppu.catchUp(cycles * 3);
            apu.catchUp(cycles);
            mapper.write(address, value, cycles);
        } else if (address >= 0x6000) {
            mapper.ram[address & 0x1FFF] = (byte) value;
        } else if (address < 0x4000) {
            ppu.catchUp(cycles * 3);
            ppu.write(address & 7, value);
        } else if (address == 0x4014) {
            cycles += 1 + (cycles & 1);
            for (int i = 0; i < 256; i++) {
                write(0x2004, read(value << 8 | i));
            }
        } else if (address == 0x4016) {
            if (strobe && (value & 1) == 0) {
                shifting[0] = buttons[0];
                shifting[1] = buttons[1];
            }
            strobe = (value & 1) != 0;
        } else if (address < 0x4018) {
            apu.catchUp(cycles);
            apu.write(address & 0x1F, value);
        }
    }

    /** One instruction. */
    void step() {
        cpu.step();
        ppu.catchUp(cycles * 3);
        apu.catchUp(cycles);
        cycles += apu.waits;
        apu.waits = 0;
        // The processor looks one cycle before the end of each instruction
        if (ppu.urgent && ppu.urgentSince <= (cycles - 1) * 3 + 1) {
            cpu.urgent = true;
            ppu.urgent = false;
        }
        cpu.wanted = mapper.interrupt || apu.interruptsBefore(cycles);
    }

    /** One picture. The numbers of the buttons that are down, added up, for both gamepads. */
    public void frame(int first, int second) {
        // Up and down together break some games, and a real cross cannot do it
        buttons[0] = possible(first);
        buttons[1] = possible(second);
        ppu.complete = false;
        while (!ppu.complete) {
            step();
        }
    }

    private static int possible(int buttons) {
        buttons = (buttons & (UP | DOWN)) == (UP | DOWN) ? buttons & ~(UP | DOWN) : buttons;
        return (buttons & (LEFT | RIGHT)) == (LEFT | RIGHT) ? buttons & ~(LEFT | RIGHT) : buttons;
    }

    /** The button at the console. The memory stays, as in a real one. */
    public void reset() {
        ppu.reset();
        apu.reset();
        cpu.reset();
    }

    /** The picture as ABGR, as Minecraft wants its textures. */
    public void render(int[] pixels) {
        for (int y = 0; y < HEIGHT; y++) {
            int[] colours = Colours.of(ppu.emphasis[y]);
            for (int x = 0, at = y * WIDTH; x < WIDTH; x++, at++) {
                pixels[at] = colours[ppu.picture[at]];
            }
        }
    }

    /** The sound since the last call, from -1 to 1, {@link #SOUND_RATE} numbers for a second. */
    public float[] takeSound() { return apu.take(); }

    /** The 8 KB that the battery of a cartridge keeps. */
    public byte[] battery() { return mapper.ram.clone(); }

    public void insertBattery(byte[] memory) { System.arraycopy(memory, 0, mapper.ram, 0, Math.min(memory.length, mapper.ram.length)); }

    private void state(State s) {
        cpu.state(s);
        ppu.state(s);
        apu.state(s);
        mapper.state(s);
        s.of(ram);
        s.of(buttons);
        s.of(shifting);
        strobe = s.of(strobe);
        cycles = s.of(cycles);
        bus = s.of(bus);
    }

    /** Everything it knows, except for the cartridge. */
    public byte[] save() {
        State.Writer writer = new State.Writer();
        writer.of(STATE_VERSION);
        writer.of(romId);
        state(writer);
        return writer.bytes();
    }

    /** @return a console that goes on from there, or null when the state is damaged, of another cartridge or of another version */
    public static Simeiko load(Rom rom, byte[] saved) {
        try {
            State.Reader reader = new State.Reader(saved);
            if (reader.of(0) != STATE_VERSION || reader.of(0L) != rom.id()) {
                return null;
            }
            Simeiko console = new Simeiko(rom);
            console.state(reader);
            return reader.isAtEnd() && console.isSane() ? console : null;
        } catch (java.nio.BufferUnderflowException e) {
            return null;
        }
    }

    /** A state comes from another player's computer, so nothing in it is certain. */
    private boolean isSane() { return mapper.isSane() && ppu.isSane() && apu.isSane() && cpu.isSane() && cycles >= 0 && cycles < 1L << 50; }

    /** The same for two consoles that do the same. */
    public int checksum() {
        CRC32 sum = new CRC32();
        sum.update(save());
        return (int) sum.getValue();
    }
}
