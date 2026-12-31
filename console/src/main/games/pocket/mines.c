/* Open every square without a mine. A number tells how many of its neighbours have one. */
#include "kit.h"
#include "mines.h"

#define WIDTH 16
#define HEIGHT 14
#define LEFT_EDGE 2
#define TOP_EDGE 3
#define CELLS (WIDTH * HEIGHT)
#define MINE 1
#define OPEN 2
#define FLAG 4
#define MEMORY ((volatile u8 *) 0xA000)

static u8 cells[HEIGHT + 2][WIDTH + 2];
static u8 waiting[CELLS], x, y, level, mines, flags, closed, begun, tick;
static u16 seconds;

static u8 around(u8 cx, u8 cy) {
    u8 i, j, count = 0;
    for (j = cy - 1; j != cy + 2; j++) {
        for (i = cx - 1; i != cx + 2; i++) {
            count += cells[j][i] & MINE;
        }
    }
    return count;
}

static void show(u8 cx, u8 cy) {
    u8 cell = cells[cy][cx], tile = T_CLOSED, count = 0;
    if (cell & FLAG) {
        tile = T_FLAG;
    } else if (cell & OPEN) {
        count = around(cx, cy);
        tile = cell & MINE ? T_MINE : count ? '0' + count : T_FREE;
    }
    ink = count > 3 ? 7 : count + 3;  /* only digits need it */
    put(cx + LEFT_EDGE - 1, cy + TOP_EDGE - 1, tile);
    ink = 0;
}

static void bury(void) {
    u8 left = mines, cx, cy;
    while (left) {
        cx = 1 + random(WIDTH);
        cy = 1 + random(HEIGHT);
        /* Never beside the first square */
        if (!(cells[cy][cx] & MINE) && ((u8) (cx - x + 1) > 2 || (u8) (cy - y + 1) > 2)) {
            cells[cy][cx] |= MINE;
            left--;
        }
    }
}

/** Opens a square, and all around an empty one. Returns 0 when there was a mine. */
static u8 open(u8 cx, u8 cy) {
    u8 first = 0, last = 0, i, j;
    if (cells[cy][cx] & (OPEN | FLAG)) {
        return 1;
    }
    cells[cy][cx] |= OPEN;
    if (cells[cy][cx] & MINE) {
        return 0;
    }
    waiting[last++] = (u8) ((cy - 1) << 4) | (cx - 1);
    while (first != last) {
        cx = (waiting[first] & 15) + 1;
        cy = (waiting[first++] >> 4) + 1;
        closed--;
        show(cx, cy);
        if (around(cx, cy)) {
            continue;
        }
        for (j = cy - 1; j != cy + 2; j++) {
            for (i = cx - 1; i != cx + 2; i++) {
                if (i && j && i <= WIDTH && j <= HEIGHT && !(cells[j][i] & (OPEN | FLAG))) {
                    cells[j][i] |= OPEN;
                    waiting[last++] = (u8) ((j - 1) << 4) | (i - 1);
                }
            }
        }
    }
    return 1;
}

static void cursor(void) {
    SPRITES[0].x = (x + LEFT_EDGE) * 8;
    SPRITES[0].y = (y + TOP_EDGE + 1) * 8;
    SPRITES[0].tile = frames & 16 ? T_CURSOR : ' ';
}

static void numbers(void) {
    number(3, 0, flags < mines ? mines - flags : 0, 2);
    number(15, 0, seconds, 3);
}

static u16 record(void) {
    volatile u8 *at = MEMORY + 2 + level * 2;
    return at[0] | (u16) at[1] << 8;
}

static void draw_all(void) {
    u8 cx, cy;
    for (cy = 1; cy <= HEIGHT; cy++) {
        for (cx = 1; cx <= WIDTH; cx++) {
            show(cx, cy);
        }
    }
}

static void play(void) {
    u8 i, alive = 1, held = 0;
    u8 *cell;
    for (cell = cells[0]; cell != cells[0] + sizeof(cells); cell++) {
        *cell = 0;
    }
    mines = 20 + level * 10;
    closed = CELLS;
    flags = begun = tick = 0;
    seconds = 0;
    x = 8;
    y = 7;
    screen_off();
    clear();
    put(1, 0, T_FLAG);
    print(10, 0, "TIME");
    print(1, 17, "A: open   B: flag");
    draw_all();
    numbers();
    screen_on();
    while (alive && closed != mines) {
        wait();
        if (begun && ++tick == 60) {
            tick = 0;
            if (seconds < 999) {
                seconds++;
            }
            numbers();
        }
        /* A key that is held goes on */
        held = pad & 15 ? held + 1 : 0;
        i = hit;
        if (held == 16) {
            held = 12;
            i |= pad & 15;
        }
        if (i & RIGHT && x < WIDTH) x++;
        if (i & LEFT && x > 1) x--;
        if (i & DOWN && y < HEIGHT) y++;
        if (i & UP && y > 1) y--;
        cursor();
        if (hit & B && !(cells[y][x] & OPEN)) {
            cells[y][x] ^= FLAG;
            flags += cells[y][x] & FLAG ? 1 : -1;
            show(x, y);
            numbers();
            sound(TICK);
        }
        if (hit & A) {
            if (!begun) {
                begun = 1;
                bury();
            }
            sound(KNOCK);
            alive = open(x, y);
        }
    }
    SPRITES[0].y = 0;
    if (alive) {
        sound(WIN);
        if (!record() || seconds < record()) {
            volatile u8 *at = MEMORY + 2 + level * 2;
            at[0] = (u8) seconds;
            at[1] = seconds >> 8;
        }
        print(0, 1, "  WELL DONE! TOP    ");
        number(16, 1, record(), 3);
    } else {
        sound(CRASH);
        for (cell = cells[0]; cell != cells[0] + sizeof(cells); cell++) {
            if (*cell & MINE) {
                *cell = MINE | OPEN;
            }
        }
        draw_all();
        put(x + LEFT_EDGE - 1, y + TOP_EDGE - 1, T_BANG);
        print(4, 1, "GAME OVER");
    }
    pause(30);
    do {
        wait();
    } while (!(hit & (A | START)));
}

void main(void) {
    u8 i;
    setup(tiles, sizeof(tiles) >> 4);
    if (MEMORY[0] != 'M' || MEMORY[1] != 'I') {
        for (i = 2; i < 8; i++) {
            MEMORY[i] = 0;
        }
        MEMORY[0] = 'M';
        MEMORY[1] = 'I';
    }
    while (1) {
        level = menu("M I N E S", "20 MINES|30 MINES|40 MINES");
        play();
    }
}
