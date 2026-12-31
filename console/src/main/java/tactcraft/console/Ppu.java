package tactcraft.console;

/**
 * Draws the picture: a background of tiles that scrolls, and 64 sprites. It works eight dots at a time and is asked to
 * catch up whenever the processor touches it, so games may change things in the middle of the picture.
 */
final class Ppu {
    static final int WIDTH = 256, HEIGHT = 240;
    private static final int DOTS = 341, LINES = 262, BLANK_LINE = 241, LAST_LINE = LINES - 1;

    private final Mapper mapper;
    /** Numbers of colours, 0 to 63, and for each line which colours are stronger. */
    final byte[] picture = new byte[WIDTH * HEIGHT], emphasis = new byte[HEIGHT];
    private final byte[] tables = new byte[0x1000], palette = new byte[32], sprites = new byte[256];
    /** Colours of the background tiles of this line: 34 tiles. */
    private final byte[] tiles = new byte[34 * 8];
    /** The sprites of this line: colour, and two flags. */
    private final byte[] spriteDots = new byte[WIDTH];
    private static final int BEHIND = 0x40, FIRST_SPRITE = 0x20;

    private int control, mask, status, spriteAt, address, nextAddress, fineX, buffer, bus;
    private boolean second;
    private int line = LAST_LINE, dot;
    private boolean odd;
    private boolean spritesHere;
    private long clock;
    /** Whether it asks for the processor, and since when. */
    boolean urgent;
    long urgentSince;
    /** Set when the picture is complete. */
    boolean complete;

    Ppu(Mapper mapper) { this.mapper = mapper; }

    void state(State s) {
        s.of(tables);
        s.of(palette);
        s.of(sprites);
        s.of(tiles);
        s.of(spriteDots);
        control = s.of(control);
        mask = s.of(mask);
        status = s.of(status);
        spriteAt = s.of(spriteAt);
        address = s.of(address);
        nextAddress = s.of(nextAddress);
        fineX = s.of(fineX);
        buffer = s.of(buffer);
        bus = s.of(bus);
        second = s.of(second);
        line = s.of(line);
        dot = s.of(dot);
        odd = s.of(odd);
        spritesHere = s.of(spritesHere);
        clock = s.of(clock);
        urgent = s.of(urgent);
        urgentSince = s.of(urgentSince);
        complete = s.of(complete);
    }

    /** Whether a state from elsewhere can be used without leaving any array. */
    boolean isSane() {
        for (byte colour : palette) {
            if (colour < 0 || colour > 63) {
                return false;
            }
        }
        for (byte tile : tiles) {
            if (tile < 0 || tile > 15) {
                return false;
            }
        }
        return spriteAt >= 0 && spriteAt < 256 && address >= 0 && address < 0x8000 && nextAddress >= 0 && nextAddress < 0x8000 && fineX >= 0 && fineX < 8
                && line >= 0 && line < LINES && dot >= 0 && dot < DOTS && clock >= 0 && clock < 1L << 52;
    }

    void reset() {
        control = mask = buffer = 0;
        second = false;
    }

    private boolean draws() { return (mask & 0x18) != 0; }

    int tile(int x, int y) { return tables[table(0x2000 | y << 5 | x)] & 0xFF; }

    // Registers

    int read(int register) {
        switch (register) {
            case 2 -> {
                if (line == BLANK_LINE) {
                    if (dot == 1) {
                        dot = 2;  // just when the flag would be set: this time it is not
                        clock++;
                    } else if (dot < 4) {
                        urgent = false;
                    }
                }
                bus = status | (hitsBefore() ? 0x40 : 0) | bus & 0x1F;
                status &= 0x7F;
                second = false;
            }
            case 4 -> bus = sprites[spriteAt] & 0xFF;
            case 7 -> {
                int at = address & 0x3FFF;
                if (at >= 0x3F00) {
                    bus = palette[colour(at)] & 0x3F | bus & 0xC0;
                    buffer = memory(at & 0x2FFF);
                } else {
                    bus = buffer;
                    buffer = memory(at);
                }
                move(address + ((control & 4) != 0 ? 32 : 1) & 0x7FFF);
            }
            default -> { }
        }
        return bus;
    }

    void write(int register, int value) {
        bus = value;
        switch (register) {
            case 0 -> {
                if ((value & 0x80) == 0) {
                    if (line == BLANK_LINE && dot < 4) {
                        urgent = false;
                    }
                } else if ((control & 0x80) == 0 && (status & 0x80) != 0) {
                    urge();
                }
                control = value;
                nextAddress = nextAddress & ~0x0C00 | (value & 3) << 10;
            }
            case 1 -> mask = value;
            case 3 -> spriteAt = value;
            case 4 -> {
                sprites[spriteAt] = (byte) ((spriteAt & 3) == 2 ? value & 0xE3 : value);
                spriteAt = spriteAt + 1 & 0xFF;
            }
            case 5 -> {
                if (second) {
                    nextAddress = nextAddress & ~0x73E0 | (value & 7) << 12 | (value & 0xF8) << 2;
                } else {
                    nextAddress = nextAddress & ~0x1F | value >> 3;
                    fineX = value & 7;
                }
                second = !second;
            }
            case 6 -> {
                if (second) {
                    nextAddress = nextAddress & 0x7F00 | value;
                    move(nextAddress);
                } else {
                    nextAddress = nextAddress & 0xFF | (value & 0x3F) << 8;
                }
                second = !second;
            }
            case 7 -> {
                int at = address & 0x3FFF;
                if (at >= 0x3F00) {
                    palette[colour(at)] = (byte) (value & 0x3F);
                } else if (at >= 0x2000) {
                    tables[table(at)] = (byte) value;
                } else if (mapper.picturesAreRam) {
                    mapper.pictures[mapper.picturesAt[at >> 10] + (at & 0x3FF)] = (byte) value;
                }
                move(address + ((control & 4) != 0 ? 32 : 1) & 0x7FFF);
            }
            default -> { }
        }
    }

    private void urge() {
        urgent = true;
        urgentSince = clock;
    }

    /** The processor changes the address. A chip on the cartridge may count that, when one wire of it goes up. */
    private void move(int to) {
        boolean up = (address & 0x1000) == 0 && (to & 0x1000) != 0;
        address = to;
        if (up && (!draws() || line >= HEIGHT && line != LAST_LINE)) {
            mapper.line();
        }
    }

    /** Whether the first sprite meets the background in the dots that were sent, but not drawn here yet. */
    private boolean hitsBefore() {
        int from = dot & ~7;
        if (line >= HEIGHT || from >= WIDTH || !spritesHere || (mask & 0x18) != 0x18 || from == 0 && (mask & 6) != 6) {
            return false;
        }
        for (int x = from; x < dot - 1; x++) {
            if ((spriteDots[x] & FIRST_SPRITE) != 0 && tiles[x + fineX] != 0 && x != 255) {
                return true;
            }
        }
        return false;
    }

    private static int colour(int at) {
        at &= 0x1F;
        return (at & 0x13) == 0x10 ? at & 0x0F : at;
    }

    private int table(int at) { return mapper.tables[at >> 10 & 3] << 10 | at & 0x3FF; }

    private int memory(int at) {
        return (at < 0x2000 ? mapper.pictures[mapper.picturesAt[at >> 10] + (at & 0x3FF)] : tables[table(at)]) & 0xFF;
    }

    // Time

    /** @param until in dots since it was switched on, three in each cycle of the processor */
    void catchUp(long until) {
        while (clock < until) {
            int left = (int) Math.min(until - clock, DOTS);
            int stop = Math.min(DOTS, dot + left);
            if (line < HEIGHT || line == LAST_LINE) {
                stop = draw(stop);
            } else if (line == BLANK_LINE && dot <= 1 && stop > 1) {
                status |= 0x80;
                if ((control & 0x80) != 0) {
                    urge();
                    urgentSince += 2 - dot;
                }
            }
            clock += stop - dot;
            dot = stop;
            if (dot == DOTS) {
                dot = 0;
                line++;
                if (line == HEIGHT) {
                    complete = true;
                } else if (line == LINES) {
                    line = 0;
                    odd = !odd;
                    if (odd && draws()) {
                        dot = 1;  // one is left out in every other picture
                    }
                }
            }
        }
    }

    /** The dots of this line up to the end of an eighth, but not beyond what is asked for. Returns where it stopped. */
    private int draw(int stop) {
        int end = Math.min(stop, (dot & ~7) + 8);
        if (dot <= 1 && end > 1 && line == LAST_LINE) {
            status &= 0x1F;
        }
        if ((end & 7) != 0 && end != DOTS || end == dot) {
            return end;  // the work of an eighth is done when it is over
        }
        boolean on = draws();
        if (end <= WIDTH) {
            if (line < HEIGHT) {
                show(end - 8);
            }
            if (on) {
                fetch((end >> 3) + 1);
                if (end == WIDTH) {
                    down();
                    address = address & ~0x041F | nextAddress & 0x041F;
                    findSprites();
                }
            }
        } else if (on) {
            if (end == 264) {
                mapper.line();
            } else if (end == 304 && line == LAST_LINE) {
                address = address & ~0x7BE0 | nextAddress & 0x7BE0;
            } else if (end == 328) {
                fetch(0);
            } else if (end == 336) {
                fetch(1);
            }
        }
        if (end == WIDTH && !on) {
            forgetSprites();
        }
        return end;
    }

    /** One tile of the background into the line, and on to the next tile. */
    private void fetch(int place) {
        if (place < 34) {
            int v = address, tile = memory(0x2000 | v & 0x0FFF);
            int shade = memory(0x23C0 | v & 0x0C00 | v >> 4 & 0x38 | v >> 2 & 7) >> (v >> 4 & 4 | v & 2) & 3;
            int row = (control & 0x10) << 8 | tile << 4 | v >> 12 & 7;
            int low = memory(row), high = memory(row | 8);
            for (int i = 0, at = place * 8; i < 8; i++) {
                int dots = low >> 7 - i & 1 | (high >> 7 - i & 1) << 1;
                tiles[at + i] = (byte) (dots == 0 ? 0 : shade << 2 | dots);
            }
        }
        if ((address & 0x1F) == 31) {
            address = address & ~0x1F ^ 0x0400;
        } else {
            address++;
        }
    }

    private void down() {
        if ((address & 0x7000) != 0x7000) {
            address += 0x1000;
            return;
        }
        address &= ~0x7000;
        int row = address & 0x03E0;
        address = row == 0x03A0 ? address & ~0x03E0 ^ 0x0800 : row == 0x03E0 ? address & ~0x03E0 : address + 0x20;
    }

    private void forgetSprites() {
        if (spritesHere) {
            java.util.Arrays.fill(spriteDots, (byte) 0);
            spritesHere = false;
        }
    }

    /** The first eight sprites of the next line. */
    private void findSprites() {
        forgetSprites();
        if (line == LAST_LINE) {
            return;  // never any in the first line
        }
        spriteAt = 0;
        int high = (control & 0x20) != 0 ? 16 : 8, found = 0;
        for (int i = 0; i < 64; i++) {
            int row = line - (sprites[i * 4] & 0xFF);
            if (row < 0 || row >= high) {
                continue;
            }
            if (++found > 8) {
                status |= 0x20;
                break;
            }
            int tile = sprites[i * 4 + 1] & 0xFF, look = sprites[i * 4 + 2], x = sprites[i * 4 + 3] & 0xFF;
            if ((look & 0x80) != 0) {
                row = high - 1 - row;
            }
            int at = high == 8 ? (control & 8) << 9 | tile << 4 | row : (tile & 1) << 12 | (tile & 0xFE) << 4 | (row & 8) << 1 | row & 7;
            int low = memory(at), up = memory(at | 8);
            for (int d = 0; d < 8 && x + d < WIDTH; d++) {
                int bit = (look & 0x40) != 0 ? d : 7 - d;
                int dots = low >> bit & 1 | (up >> bit & 1) << 1;
                if (dots != 0 && (spriteDots[x + d] & 3) == 0) {
                    spriteDots[x + d] = (byte) (0x10 | (look & 3) << 2 | dots | ((look & 0x20) != 0 ? BEHIND : 0) | (i == 0 ? FIRST_SPRITE : 0));
                    spritesHere = true;
                }
            }
        }
    }

    /** Eight dots of the picture. */
    private void show(int from) {
        int out = line * WIDTH + from, grey = (mask & 1) != 0 ? 0x30 : 0x3F;
        if (from == 0) {
            emphasis[line] = (byte) (mask >> 5);
        }
        if (!draws()) {
            byte colour = (byte) (palette[(address & 0x3F00) == 0x3F00 ? colour(address) : 0] & grey);
            for (int i = 0; i < 8; i++) {
                picture[out + i] = colour;
            }
            return;
        }
        boolean background = (mask & 8) != 0 && (from > 0 || (mask & 2) != 0);
        boolean things = spritesHere && (mask & 0x10) != 0 && (from > 0 || (mask & 4) != 0);
        for (int i = 0; i < 8; i++) {
            int colour = background ? tiles[from + i + fineX] : 0;
            if (things) {
                int sprite = spriteDots[from + i];
                if ((sprite & 3) != 0) {
                    if (colour != 0 && (sprite & FIRST_SPRITE) != 0 && from + i != 255) {
                        status |= 0x40;
                    }
                    if (colour == 0 || (sprite & BEHIND) == 0) {
                        colour = sprite & 0x1F;
                    }
                }
            }
            picture[out + i] = (byte) (palette[colour] & grey);
        }
    }
}
