package tactcraft.console;

import java.util.zip.CRC32;

/**
 * The pocket console with a cartridge in it. Like {@link Simeiko} it always does the same for the same buttons, so two
 * players with a cable between their consoles each compute both of them, and the cable has no delay.
 */
public final class PocketKhlop {
    public static final int WIDTH = PocketPpu.WIDTH, HEIGHT = PocketPpu.HEIGHT, SOUND_RATE = PocketApu.RATE;
    public static final int RIGHT = 1, LEFT = 2, UP = 4, DOWN = 8, A = 16, B = 32, SELECT = 64, START = 128;
    private static final int STATE_VERSION = 2, FRAME = PocketPpu.LINE * PocketPpu.LINES, BYTE = 8 * 512;
    /** The name comes down, then it rings. */
    private static final int BOOT = 110, DOWN_AT = 64;
    /** The clock of the processor stands for so long when it changes its speed. */
    private static final int CHANGE = 2050;
    /** As ABGR: the green of a screen without a lamp, from light to dark, and the empty one. */
    private static final int[] SHADES = {0xFF1CB094, 0xFF2D8A62, 0xFF306230, 0xFF0F380F, 0xFF24BCA0};
    /** What the console with colours makes of games without any, for each way that is held at the start: background, sprites, other sprites. As RGB. */
    private static final int[][] TINTS = {
            {0xFFFFFF, 0x7BDC5A, 0x2A74B8, 0x101828, 0xFFFFFF, 0xFF9C6A, 0xC83C30, 0x301010, 0xFFFFFF, 0x8CC8FF, 0x3860D0, 0x101840},
            {0xFFF6E0, 0xE8B070, 0x985038, 0x301810, 0xFFFFFF, 0x9CD870, 0x388048, 0x102818, 0xFFFFFF, 0xFFB0A0, 0xB83848, 0x381018},
            {0xE8F8FF, 0x80C0F0, 0x3868B8, 0x101838, 0xFFFFFF, 0xFFD868, 0xD07820, 0x382008, 0xFFFFFF, 0xF8A0C8, 0xB04080, 0x301028},
            {0xFFFFFF, 0xB0B0B8, 0x606070, 0x101018, 0xFFFFFF, 0xB0B0B8, 0x606070, 0x101018, 0xFFFFFF, 0xB0B0B8, 0x606070, 0x101018},
            {0xFFFFD8, 0xF8C0C8, 0x9088D8, 0x282850, 0xFFFFFF, 0xF8A890, 0xC05870, 0x381830, 0xFFFFFF, 0x98D8C8, 0x4088A0, 0x102838}};
    /** Of the letters of its name, for the console with colours. */
    private static final int[] LETTERS = {0xD83C3C, 0xE08828, 0xC8A818, 0x48A840, 0x2888C8, 0x5058C8, 0x9848B0, 0xD04088};
    /** Colours of 15 bits as ABGR, as they look on such a screen: less bright than on a monitor. */
    private static final int[] SEEN = new int[1 << 15];

    static {
        for (int i = 0; i < SEEN.length; i++) {
            int red = i & 31, green = i >> 5 & 31, blue = i >> 10;
            SEEN[i] = 0xFF000000 | Math.min(960, red * 6 + green * 4 + blue * 22) >> 2 << 16 | Math.min(960, green * 24 + blue * 8) >> 2 << 8
                    | Math.min(960, red * 26 + green * 4 + blue * 2) >> 2;
        }
    }

    private static final String[] NAME = {
            "FC0000E0003000E6E0380000",
            "660000600030006660180000",
            "667C7C667CFC006C6C187CDC",
            "7CC6C66CC63000787618C666",
            "60C6C078FE30006C6618C666",
            "60C6C66CC03600666618C67C",
            "F07C7CE67C1C00E6E63C7C60",
            "0000000000000000000000F0"};

    private final PocketCartridge cartridge;
    /** Whether it is the one with colours, and whether the game knows that. */
    private final boolean coloured, colours;
    private final PocketPpu ppu;
    private final PocketApu apu = new PocketApu();
    private final Sm83 cpu;
    private final byte[] ram, high = new byte[0x7F];
    private final long romId;
    private int buttons, padLines = 0x30, allowed, wanted = 1;
    private int counter = 0xABCC, timer, modulo, control, reload;
    private int dmaPage, dmaAt = 160, dmaWait;
    private boolean dmaBusy, reloaded;
    private int serial, serialControl, serialLeft, boot = BOOT;
    private long clocks, due;
    private PocketKhlop other;
    // Only with colours
    private int videoBank, ramBank = 1, palette, spritePalette, tint;
    private boolean fast, armed, half;
    /** Copying into the video memory, all at once or 16 bytes after each line. */
    private int copyFrom, copyTo, copyLeft;
    private boolean copying, moving;

    /** One without colours. */
    public PocketKhlop(PocketRom rom, int chance) { this(rom, chance, false); }

    /**
     * @param chance any number: no two real ones start with quite the same clock, and games make their dice of it
     * @param coloured whether it is the console with colours
     */
    public PocketKhlop(PocketRom rom, int chance, boolean coloured) {
        this.coloured = coloured;
        colours = coloured && rom.colours();
        ppu = new PocketPpu(colours);
        ram = new byte[colours ? 0x8000 : 0x2000];
        romId = rom.id();
        counter = counter + chance * 4 & 0xFFFC;
        cartridge = new PocketCartridge(rom);
        cpu = new Sm83(new Sm83.Bus() {
            @Override
            public int read(int address) {
                tick();
                return PocketKhlop.this.read(address);
            }

            @Override
            public void write(int address, int value) {
                tick();
                PocketKhlop.this.write(address, value);
            }

            @Override
            public void idle() { tick(); }

            @Override
            public void stop() { PocketKhlop.this.stop(); }

            @Override
            public int pending() { return flags() & allowed & 0x1F; }

            @Override
            public void acknowledge(int bit) {
                flags();
                wanted &= ~bit;
            }
        });
        if (coloured) {
            cpu.begin(colours ? new int[] {0, 0, 0xFF, 0x56, 0, 0x0D, 0x80, 0x11} : new int[] {0, 0, 0, 8, 0, 0x7C, 0x80, 0x11});
        }
    }

    Sm83 cpu() { return cpu; }

    private int flags() {
        wanted |= ppu.interrupts;
        ppu.interrupts = 0;
        return wanted;
    }

    /** Four clocks for everything but the processor. */
    private void tick() {
        clocks += fast ? 2 : 4;
        reloaded = reload > 0 && --reload == 0;
        if (reloaded) {
            timer = modulo;
            wanted |= 4;
        }
        count(counter + 4 & 0xFFFF);
        half = fast && !half;
        if (!half) {  // picture and sound do not go faster
            ppu.step();
            apu.step();
            cartridge.pass(4);
        }
        if (dmaWait > 0) {
            dmaWait--;
        } else if (dmaAt == 160) {
            dmaBusy = false;
        } else {
            dmaBusy = true;
            ppu.sprites[dmaAt] = (byte) memory(dmaPage << 8 | dmaAt);
            dmaAt++;
        }
        if (serialLeft > 0 && (serialLeft -= 4) == 0) {
            int answer = other == null ? 0xFF : other.answer(serial);
            finish(answer);
        }
        if (ppu.lineDone) {
            ppu.lineDone = false;
            if (copying && !moving && !cpu.isHalted()) {
                copy();
            }
        }
    }

    /** 16 bytes into the video memory, for which the processor waits. */
    private void copy() {
        moving = true;
        for (int i = 0; i < 16; i++) {
            ppu.video[videoBank << 13 | copyTo++ & 0x1FFF] = (byte) (copyFrom >> 13 == 4 ? 0xFF : memory(copyFrom));
            copyFrom = copyFrom + 1 & 0xFFFF;
        }
        copyTo &= 0x1FFF;
        for (int i = fast ? 16 : 8; i > 0; i--) {
            tick();
        }
        moving = false;
        copyLeft = copyLeft - 1 & 0x7F;
        copying &= copyLeft != 0x7F;
    }

    private void startCopy(int value) {
        if (copying && (value & 0x80) == 0) {
            copying = false;  // stops the one after each line
            copyLeft = value & 0x7F;
            return;
        }
        copyLeft = value & 0x7F;
        copying = true;
        if ((value & 0x80) == 0) {
            while (copying) {
                copy();
            }
        }
    }

    /** Changes the speed if the game has asked for it. Else it would sleep until a button is pressed, which the games that use it do not mind. */
    private void stop() {
        write(0xFF04, 0);
        if (armed) {
            armed = half = false;
            fast = !fast;
            for (int i = 0; i < CHANGE; i++) {
                tick();
            }
        }
    }

    /** The other console sends the clock. Without a wish to receive, nothing is there for it. */
    private int answer(int value) {
        if ((serialControl & 0x81) != 0x80) {
            return 0xFF;
        }
        int mine = serial;
        finish(value);
        return mine;
    }

    private void finish(int value) {
        serial = value;
        serialControl &= 0x7F;
        wanted |= 8;
    }

    private boolean timerBit(int counter) { return (control & 4) != 0 && (counter >> switch (control & 3) { case 0 -> 9; case 1 -> 3; case 2 -> 5; default -> 7; } & 1) != 0; }

    private void count(int next) {
        boolean before = timerBit(counter);
        boolean sound = (counter & (fast ? 0x2000 : 0x1000)) != 0 && (next & (fast ? 0x2000 : 0x1000)) == 0;
        counter = next;
        if (before && !timerBit(next)) {
            advance();
        }
        if (sound) {
            apu.sequence();
        }
    }

    private void advance() {
        timer = timer + 1 & 0xFF;
        if (timer == 0) {
            reload = 1;
        }
    }

    private int memory(int address) {
        return switch (address >> 13) {
            case 0, 1, 2, 3 -> cartridge.read(address);
            case 4 -> ppu.video[videoBank << 13 | address & 0x1FFF] & 0xFF;
            case 5 -> cartridge.readRam(address);
            default -> ram[inRam(address)] & 0xFF;
        };
    }

    private int inRam(int address) { return (address & 0x1000) == 0 ? address & 0xFFF : ramBank << 12 | address & 0xFFF; }

    private int read(int address) {
        if (address < 0xFE00) {
            return address >> 13 == 4 && !ppu.videoOpen() ? 0xFF : memory(address);
        }
        if (address < 0xFF00) {
            return address >= 0xFEA0 ? 0 : dmaBusy || !ppu.spritesOpen() ? 0xFF : ppu.sprites[address & 0xFF] & 0xFF;
        }
        if (address >= 0xFF80) {
            return address == 0xFFFF ? allowed : high[address & 0x7F] & 0xFF;
        }
        int low = address & 0x7F;
        if (low >= 0x10 && low < 0x40) {
            return apu.read(low - 0x10);
        }
        return switch (low) {
            case 0x00 -> {
                int down = ((padLines & 0x10) == 0 ? buttons & 0xF : 0) | ((padLines & 0x20) == 0 ? buttons >> 4 : 0);
                yield 0xC0 | padLines | ~down & 0xF;
            }
            case 0x01 -> serial;
            case 0x02 -> serialControl | (colours ? 0x7C : 0x7E);
            case 0x04 -> counter >> 8;
            case 0x05 -> timer;
            case 0x06 -> modulo;
            case 0x07 -> control | 0xF8;
            case 0x0F -> flags() | 0xE0;
            case 0x40 -> ppu.control;
            case 0x41 -> ppu.status();
            case 0x42 -> ppu.scrollY;
            case 0x43 -> ppu.scrollX;
            case 0x44 -> ppu.line();
            case 0x45 -> ppu.compare;
            case 0x46 -> dmaPage;
            case 0x47 -> ppu.background;
            case 0x48 -> ppu.first;
            case 0x49 -> ppu.second;
            case 0x4A -> ppu.windowY;
            case 0x4B -> ppu.windowX;
            default -> colours ? readColours(low) : 0xFF;
        };
    }

    private int readColours(int low) {
        return switch (low) {
            case 0x4D -> 0x7E | (fast ? 0x80 : 0) | (armed ? 1 : 0);
            case 0x4F -> 0xFE | videoBank;
            case 0x55 -> copying ? copyLeft : 0x80 | copyLeft;
            case 0x56 -> 0x3E;  // nobody shines a light at it
            case 0x68 -> palette | 0x40;
            case 0x69 -> ppu.videoOpen() ? ppu.palettes[palette & 0x3F] & 0xFF : 0xFF;
            case 0x6A -> spritePalette | 0x40;
            case 0x6B -> ppu.videoOpen() ? ppu.palettes[0x40 | spritePalette & 0x3F] & 0xFF : 0xFF;
            case 0x70 -> 0xF8 | ramBank;
            default -> 0xFF;
        };
    }

    private void writeColours(int low, int value) {
        switch (low) {
            case 0x4D -> armed = (value & 1) != 0;
            case 0x4F -> videoBank = value & 1;
            case 0x51 -> copyFrom = value << 8 | copyFrom & 0xFF;
            case 0x52 -> copyFrom = copyFrom & 0xFF00 | value & 0xF0;
            case 0x53 -> copyTo = (value & 0x1F) << 8 | copyTo & 0xFF;
            case 0x54 -> copyTo = copyTo & 0x1F00 | value & 0xF0;
            case 0x55 -> startCopy(value);
            case 0x68 -> palette = value & 0xBF;
            case 0x69 -> {
                if (ppu.videoOpen()) {
                    ppu.palettes[palette & 0x3F] = (byte) value;
                }
                palette = (palette & 0x80) != 0 ? 0x80 | palette + 1 & 0x3F : palette;
            }
            case 0x6A -> spritePalette = value & 0xBF;
            case 0x6B -> {
                if (ppu.videoOpen()) {
                    ppu.palettes[0x40 | spritePalette & 0x3F] = (byte) value;
                }
                spritePalette = (spritePalette & 0x80) != 0 ? 0x80 | spritePalette + 1 & 0x3F : spritePalette;
            }
            case 0x70 -> ramBank = Math.max(1, value & 7);
            default -> { }
        }
    }

    private void write(int address, int value) {
        if (address < 0x8000) {
            cartridge.write(address, value);
        } else if (address < 0xA000) {
            if (ppu.videoOpen()) {
                ppu.video[videoBank << 13 | address & 0x1FFF] = (byte) value;
            }
        } else if (address < 0xC000) {
            cartridge.writeRam(address, value);
        } else if (address < 0xFE00) {
            ram[inRam(address)] = (byte) value;
        } else if (address < 0xFF00) {
            if (address < 0xFEA0 && !dmaBusy && ppu.spritesOpen()) {
                ppu.sprites[address & 0xFF] = (byte) value;
            }
        } else if (address == 0xFFFF) {
            allowed = value;
        } else if (address >= 0xFF80) {
            high[address & 0x7F] = (byte) value;
        } else if ((address & 0x7F) >= 0x10 && (address & 0x7F) < 0x40) {
            apu.write((address & 0x7F) - 0x10, value);
        } else {
            switch (address & 0x7F) {
                case 0x00 -> padLines = value & 0x30;
                case 0x01 -> serial = value;
                case 0x02 -> {
                    serialControl = value & (colours ? 0x83 : 0x81);
                    serialLeft = (serialControl & 0x81) != 0x81 ? 0 : (serialControl & 2) != 0 ? BYTE / 32 : BYTE;
                }
                case 0x04 -> count(0);
                case 0x05 -> {
                    if (!reloaded) {
                        timer = value;
                        reload = 0;
                    }
                }
                case 0x06 -> {
                    modulo = value;
                    timer = reloaded ? value : timer;
                }
                case 0x07 -> {
                    boolean before = timerBit(counter);
                    control = value & 7;
                    if (before && !timerBit(counter)) {
                        advance();
                    }
                }
                case 0x0F -> {
                    flags();
                    wanted = value & 0x1F;
                }
                case 0x40 -> ppu.writeControl(value);
                case 0x41 -> ppu.writeStatus(value);
                case 0x42 -> ppu.scrollY = value;
                case 0x43 -> ppu.scrollX = value;
                case 0x45 -> ppu.writeCompare(value);
                case 0x46 -> {
                    dmaPage = value;
                    dmaAt = 0;
                    dmaWait = 1;
                }
                case 0x47 -> ppu.background = value;
                case 0x48 -> ppu.first = value;
                case 0x49 -> ppu.second = value;
                case 0x4A -> ppu.windowY = value;
                case 0x4B -> ppu.windowX = value;
                default -> {
                    if (colours) {
                        writeColours(address & 0x7F, value);
                    }
                }
            }
        }
    }

    // ---- Pictures ----

    private void press(int now) {
        now &= 0xFF;
        now = (now & (UP | DOWN)) == (UP | DOWN) ? now & ~(UP | DOWN) : now;
        now = (now & (LEFT | RIGHT)) == (LEFT | RIGHT) ? now & ~(LEFT | RIGHT) : now;
        if ((now & ~buttons) != 0) {
            wanted |= 16;
        }
        buttons = now;
    }

    private void begin(int now) {
        press(now);
        due += FRAME;
        if (boot > 0) {
            boot(now);
        }
    }

    /** What the console does itself before the game: our own, not that of any maker. */
    private void boot(int now) {
        boot--;
        tint = (now & UP) != 0 ? 1 : (now & LEFT) != 0 ? 2 : (now & RIGHT) != 0 ? 3 : (now & DOWN) != 0 ? 4 : tint;
        int passed = BOOT - boot, top = Math.min(passed, DOWN_AT);
        java.util.Arrays.fill(ppu.picture, (byte) 0);
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 96; x++) {
                if ((Character.digit(NAME[y].charAt(x >> 2), 16) >> 3 - (x & 3) & 1) != 0) {
                    ppu.picture[(top + y) * WIDTH + 32 + x] = (byte) (coloured ? 32 | x / 12 : 3);
                }
            }
        }
        if (passed == DOWN_AT || passed == DOWN_AT + 6) {
            int height = passed == DOWN_AT ? 1798 : 1923;
            apu.write(0x01, 0x80);
            apu.write(0x02, 0xF2);
            apu.write(0x03, height & 0xFF);
            apu.write(0x04, 0x80 | height >> 8);
        }
        while (clocks < due) {
            clocks += 4;
            if ((clocks & 0x1FFF) == 0) {
                apu.sequence();
            }
            apu.step();
        }
    }

    /** One picture. */
    public void frame(int buttons) {
        other = null;
        begin(buttons);
        while (clocks < due) {
            cpu.step();
        }
    }

    /** One picture of two consoles with a cable between them. */
    public static void frame(PocketKhlop first, int firstButtons, PocketKhlop second, int secondButtons) {
        first.other = second;
        second.other = first;
        first.begin(firstButtons);
        second.begin(secondButtons);
        while (true) {
            long left = first.due - first.clocks, right = second.due - second.clocks;
            if (left <= 0 && right <= 0) {
                break;
            }
            (left >= right ? first : second).cpu.step();
        }
        first.other = second.other = null;
    }

    /** The picture as ABGR, as Minecraft wants its textures. */
    public void render(int[] pixels) {
        if (colours && boot == 0) {
            for (int i = 0; i < ppu.dots.length; i++) {
                pixels[i] = SEEN[ppu.dots[i]];
            }
            return;
        }
        for (int i = 0; i < ppu.picture.length; i++) {
            int dot = ppu.picture[i];
            pixels[i] = !coloured ? SHADES[dot & 7] : (dot & 32) != 0 ? turn(LETTERS[dot & 7]) : (dot & 4) != 0 ? 0xFFFFFFFF : turn(TINTS[tint][(dot >> 3) * 4 + (dot & 3)]);
        }
    }

    private static int turn(int rgb) { return 0xFF000000 | (rgb & 0xFF) << 16 | rgb & 0xFF00 | rgb >> 16; }

    public boolean isColoured() { return coloured; }

    /** For tests: the shade of a dot, 0 to 3, or 4 while the screen is off. */
    public int shade(int x, int y) { return ppu.picture[y * WIDTH + x] & 7; }

    /** For tests: what the processor would read, without any effect. */
    public int look(int address) { return address >= 0xFF80 ? high[address & 0x7F] & 0xFF : memory(address); }

    /** The sound since the last call, from -1 to 1, {@link #SOUND_RATE} numbers for a second. */
    public float[] takeSound() { return apu.take(); }

    /** What the battery of a cartridge keeps. */
    public byte[] battery() { return cartridge.ram.clone(); }

    public void insertBattery(byte[] memory) { System.arraycopy(memory, 0, cartridge.ram, 0, Math.min(memory.length, cartridge.ram.length)); }

    // ---- State ----

    private void state(State s) {
        cpu.state(s);
        ppu.state(s);
        apu.state(s);
        cartridge.state(s);
        s.of(ram);
        s.of(high);
        buttons = s.of(buttons);
        padLines = s.of(padLines);
        allowed = s.of(allowed);
        wanted = s.of(wanted);
        counter = s.of(counter);
        timer = s.of(timer);
        modulo = s.of(modulo);
        control = s.of(control);
        reload = s.of(reload);
        dmaPage = s.of(dmaPage);
        dmaAt = s.of(dmaAt);
        dmaWait = s.of(dmaWait);
        dmaBusy = s.of(dmaBusy);
        reloaded = s.of(reloaded);
        serial = s.of(serial);
        serialControl = s.of(serialControl);
        serialLeft = s.of(serialLeft);
        boot = s.of(boot);
        clocks = s.of(clocks);
        due = s.of(due);
        videoBank = s.of(videoBank);
        ramBank = s.of(ramBank);
        palette = s.of(palette);
        spritePalette = s.of(spritePalette);
        tint = s.of(tint);
        fast = s.of(fast);
        armed = s.of(armed);
        half = s.of(half);
        copyFrom = s.of(copyFrom);
        copyTo = s.of(copyTo);
        copyLeft = s.of(copyLeft);
        copying = s.of(copying);
    }

    /** Everything it knows, except for the cartridge. */
    public byte[] save() {
        State.Writer writer = new State.Writer();
        writer.of(STATE_VERSION);
        writer.of(romId);
        writer.of(coloured);
        state(writer);
        return writer.bytes();
    }

    /** @return a console that goes on from there, or null when the state is damaged, of another cartridge or of another version */
    public static PocketKhlop load(PocketRom rom, byte[] saved) {
        try {
            State.Reader reader = new State.Reader(saved);
            if (reader.of(0) != STATE_VERSION || reader.of(0L) != rom.id()) {
                return null;
            }
            PocketKhlop console = new PocketKhlop(rom, 0, reader.of(false));
            console.state(reader);
            return reader.isAtEnd() && console.isSane() ? console : null;
        } catch (java.nio.BufferUnderflowException e) {
            return null;
        }
    }

    /** A state comes from another player's computer, so nothing in it is certain. */
    private boolean isSane() {
        return cpu.isSane() && ppu.isSane() && apu.isSane() && cartridge.isSane() && (buttons | allowed | timer | modulo | dmaPage | serial | serialControl) >>> 8 == 0
                && (padLines & ~0x30) == 0 && (wanted & ~0x1F) == 0 && counter >>> 16 == 0 && (counter & 3) == 0 && (colours ? videoBank >>> 1 == 0 && ramBank > 0 && ramBank < 8 && ((palette | spritePalette) & ~0xBF) == 0
                && copyFrom >>> 16 == 0 && copyTo >>> 13 == 0 && copyLeft >>> 7 == 0 : videoBank == 0 && ramBank == 1 && !fast && !armed && !half && !copying)
                && (fast || !half) && tint >= 0 && tint < TINTS.length && control >>> 3 == 0 && reload >= 0 && reload <= 1
                && dmaAt >= 0 && dmaAt <= 160 && dmaWait >= 0 && dmaWait <= 1 && serialLeft >= 0 && serialLeft <= BYTE && (serialLeft & 3) == 0
                && boot >= 0 && boot <= BOOT && clocks >= 0 && clocks < 1L << 50 && (clocks & (colours ? 1 : 3)) == 0 && Math.abs(due - clocks) < FRAME;
    }

    /** The same for two consoles that do the same. */
    public int checksum() {
        CRC32 sum = new CRC32();
        sum.update(save());
        return (int) sum.getValue();
    }
}
