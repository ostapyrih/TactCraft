#include "kit.h"
#include "font.h"

#define MAP ((volatile u8 *) 0x9800)
#define HELLO 0x55
#define SILENCE 0xFF
#define PATIENCE 90

u8 ink, pad, hit, me, pads[2], hits[2];
volatile u8 frames, shown, queued, linked;
u8 queue[64];
static u16 chance;
static u8 on;

static void load(volatile u8 *to, const u8 *from, u16 count) {
    while (count--) {
        *to++ = *from++;
    }
}

void setup(const u8 *tiles, u8 count) {
    u16 i;
    volatile u8 *to = (volatile u8 *) 0x8200;
    REG(0xFF) = 0;
    while (REG(0x44) != 144) { }
    REG(0x40) = 0;
    on = 0;
    for (i = 0; i < sizeof(font); i++) {
        *to++ = font[i];
        *to++ = font[i];
    }
    load((volatile u8 *) 0x8800, tiles, (u16) count << 4);
    /* Without colours nothing hears any of this */
    REG(0x68) = REG(0x6A) = 0x80;
    for (i = 0; i < 64; i++) {
        REG(0x69) = colours[i];
        REG(0x6B) = colours[64 + i];
    }
    REG(0x47) = 0xE4;
    REG(0x48) = 0xE4;
    REG(0x49) = 0xE4;
    REG(0x42) = REG(0x43) = 0;
    REG(0x26) = 0x80;
    REG(0x24) = 0x55;
    REG(0x25) = 0xFF;
    REG(0x0F) = 0;
    REG(0xFF) = 9;
    __asm__("ei");
    clear();
}

static void keys(void) {
    u8 now;
    REG(0) = 0x20;
    now = REG(0);
    now = ~REG(0) & 15;
    REG(0) = 0x10;
    pad = REG(0);
    pad = REG(0);
    pad = REG(0);
    pad = now | (u8) (~pad << 4);
    REG(0) = 0x30;
}

void wait(void) {
    u8 before = pad;
    shown = 0;
    while (!shown) {
        __asm__("halt");
        __asm__("nop");
    }
    keys();
    hit = pad & ~before;
    chance += hit ? REG(4) : 0;
}

void pause(u8 count) {
    while (count--) {
        wait();
    }
}

void screen_off(void) {
    if (on) {
        shown = 0;
        while (!shown) { }
        REG(0x40) = 0;
        on = 0;
    }
}

void screen_on(void) {
    REG(0x40) = 0x93;
    on = 1;
}

void clear(void) {
    u16 i;
    u8 was = on;
    screen_off();
    for (i = 0; i < 1024; i++) {
        REG(0x4F) = 1;
        MAP[i] = 0;
        REG(0x4F) = 0;
        MAP[i] = ' ';
    }
    for (i = 0; i < 160; i++) {
        ((u8 *) 0xC000)[i] = 0;
    }
    if (was) {
        screen_on();
    }
}

void put(u8 x, u8 y, u8 tile) {
    u16 at = 0x9800 + ((u16) y << 5) + x;
    u8 *to, look = tile & 0x80 ? paints[tile & 0x7F] : ink;
    if (!on) {
        /* First how it looks, in the other bank: without one, the tile covers it */
        REG(0x4F) = 1;
        *(volatile u8 *) at = look;
        REG(0x4F) = 0;
        *(volatile u8 *) at = tile;
        return;
    }
    while (queued == 16) { }
    REG(0xFF) = 8;
    to = queue + queued * 4;
    to[0] = (u8) at;
    to[1] = at >> 8;
    to[2] = look;
    to[3] = tile;
    queued++;
    REG(0xFF) = 9;
}

void print(u8 x, u8 y, const char *text) {
    while (*text) {
        put(x++, y, *text++);
    }
}

void number(u8 x, u8 y, u16 value, u8 digits) {
    x += digits;
    while (digits--) {
        put(--x, y, '0' + value % 10);
        value /= 10;
    }
}

void seed(u8 value) { chance = value * 257 + 1; }

u8 random(u8 below) {
    chance = chance * 25173 + 13849;
    return (u8) (((chance >> 8) * below) >> 8);
}

void sound(u8 which) {
    switch (which) {
        case TICK:
            REG(0x16) = 0x80; REG(0x17) = 0x51; REG(0x18) = 0x00; REG(0x19) = 0x87;
            break;
        case EAT:
            REG(0x10) = 0x15; REG(0x11) = 0x80; REG(0x12) = 0xA2; REG(0x13) = 0x00; REG(0x14) = 0x86;
            break;
        case CRASH:
            REG(0x21) = 0xF3; REG(0x22) = 0x62; REG(0x23) = 0x80;
            break;
        case WIN:
            REG(0x10) = 0x34; REG(0x11) = 0x80; REG(0x12) = 0xC7; REG(0x13) = 0x00; REG(0x14) = 0x85;
            break;
        default:
            REG(0x16) = 0x80; REG(0x17) = 0x71; REG(0x18) = 0x00; REG(0x19) = 0x85;
    }
}

u8 menu(const char *title, const char *lines) {
    u8 at = 0, i, count = 1;
    screen_off();
    clear();
    for (i = 0; title[i]; i++) { }
    print((20 - i) >> 1, 3, title);
    for (i = 4; *lines; lines++) {
        if (*lines == '|') {
            count++;
            i = 4;
        } else {
            put(i++, 6 + count * 2, *lines);
        }
    }
    print(4, 17, "Pixelon 1990");
    put(2, 8, '>');
    screen_on();
    while (1) {
        wait();
        if (hit & (UP | DOWN)) {
            put(2, 8 + at * 2, ' ');
            at = hit & DOWN ? (at + 1 == count ? 0 : at + 1) : at ? at - 1 : count - 1;
            put(2, 8 + at * 2, '>');
            sound(TICK);
        }
        if (hit & (A | START)) {
            sound(EAT);
            return at;
        }
    }
}

/* The one that sends the clock decides when; the other one waits with its byte ready. */

static u8 send(u8 value) {
    linked = 0;
    REG(1) = value;
    REG(2) = 0x81;
    while (!linked) { }
    return REG(1);
}

static void offer(u8 value) {
    linked = 0;
    REG(1) = value;
    REG(2) = 0x80;
}

u8 connect(void) {
    u8 turn, i;
    screen_off();
    clear();
    print(0, 6, "Waiting for the");
    print(0, 7, "other player ...");
    print(0, 10, "Connect the cable");
    print(0, 11, "and choose 2 PLAYERS");
    print(0, 16, "B: back");
    screen_on();
    while (1) {
        /* Listen for a while, then call. The two never do the same for long. */
        offer(HELLO);
        turn = 3 + (REG(4) & 15);
        while (turn-- && !linked) {
            wait();
            if (hit & B) {
                REG(2) = 0;
                return 0;
            }
        }
        if (linked) {
            me = 1;
            i = REG(1);
            break;
        }
        if (send(HELLO) == HELLO) {
            me = 0;
            break;
        }
    }
    pads[0] = pads[1] = 0;
    /* The first tells the second where chance begins. */
    if (me) {
        offer(0);
        for (turn = 0; !linked; turn++) {
            if (turn == PATIENCE) {
                return 0;
            }
            wait();
        }
        seed(REG(1));
    } else {
        i = REG(4) & 127;
        for (turn = 0; send(i) == SILENCE; turn++) {
            if (turn == PATIENCE) {
                return 0;
            }
            wait();
        }
        seed(i);
    }
    sound(WIN);
    return 1;
}

u8 wait_both(void) {
    u8 mine, other, turn, before0 = pads[0], before1 = pads[1];
    wait();
    /* START and B do the same as A here, so seven bits are enough. */
    mine = pad & 0x7F;
    if (pad & START) {
        mine |= A;
    }
    if (me) {
        offer(mine);
        for (turn = 0; !linked; ) {
            if (shown) {
                shown = 0;
                if (++turn == PATIENCE) {
                    REG(2) = 0;
                    return 0;
                }
            }
        }
        other = REG(1);
        pads[0] = other;
        pads[1] = mine;
    } else {
        shown = 0;
        for (turn = 0; (other = send(mine)) & 0x80; ) {
            if (shown) {
                shown = 0;
                if (++turn == PATIENCE) {
                    return 0;
                }
            }
        }
        pads[0] = mine;
        pads[1] = other;
    }
    hits[0] = pads[0] & ~before0;
    hits[1] = pads[1] & ~before1;
    return 1;
}

void lost(void) {
    sound(CRASH);
    screen_off();
    clear();
    print(2, 7, "The other player");
    print(2, 8, "is gone.");
    print(2, 11, "Is the cable in?");
    screen_on();
    do {
        wait();
    } while (!(hit & (A | B | START)));
}
