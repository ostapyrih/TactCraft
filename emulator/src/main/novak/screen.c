#include "kernel.h"

#define WIDTH 80
#define HEIGHT 25
#define VIDEO ((volatile u16 *) 0xB8000)

static u16 pages[SCREENS][WIDTH * HEIGHT];
static volatile int visible;
static int column, row;

static void put(int screen, int at, u16 cell) {
    pages[screen][at] = cell;
    if (screen == visible) {
        VIDEO[at] = cell;
    }
}

static void place_cursor(void) {
    u32 at = visible == CONSOLE ? row * WIDTH + column : WIDTH * HEIGHT;  /* out of sight on the others */
    out8(0x3D4, 14);
    out8(0x3D5, at >> 8);
    out8(0x3D4, 15);
    out8(0x3D5, at);
}

void show(int screen) {
    visible = screen;
    memcpy((void *) VIDEO, pages[screen], sizeof pages[screen]);
    place_cursor();
    wake((const void *) &visible);
}

int shown(void) { return visible; }

void wait_until_shown(int screen) { WAIT_WHILE(visible != screen, (const void *) &visible, 0); }

void fill(int screen, int x, int y, int width, int height, u8 colour, u8 c) {
    for (int j = y; j < y + height; j++) {
        for (int i = x; i < x + width; i++) {
            put(screen, j * WIDTH + i, colour << 8 | c);
        }
    }
}

void clear_console(void) {
    fill(CONSOLE, 0, 0, WIDTH, HEIGHT, WHITE, ' ');
    column = row = 0;
    place_cursor();
    line_clear();
}

static void next_line(void) {
    column = 0;
    if (++row == HEIGHT) {
        row--;
        u16 *page = pages[CONSOLE];
        memcpy(page, page + WIDTH, (HEIGHT - 1) * WIDTH * 2);
        for (int i = (HEIGHT - 1) * WIDTH; i < HEIGHT * WIDTH; i++) {
            page[i] = WHITE << 8 | ' ';
        }
        if (visible == CONSOLE) {
            memcpy((void *) VIDEO, page, sizeof pages[CONSOLE]);
        }
    }
}

static void print_char(u8 colour, char c) {
    line_put(colour, c);
    if (c == '\n') {
        next_line();
    } else if (c == '\b') {
        if (column > 0) {
            put(CONSOLE, row * WIDTH + --column, WHITE << 8 | ' ');
        }
    } else {
        put(CONSOLE, row * WIDTH + column, colour << 8 | (u8) c);
        if (++column == WIDTH) {
            next_line();
        }
    }
}

static void print_list(u8 colour, const char *text, __builtin_va_list list) {
    char line[256];
    format_list(line, sizeof line, text, list);
    for (char *c = line; *c; c++) {
        print_char(colour, *c);
    }
    place_cursor();
}

void print(const char *text, ...) {
    __builtin_va_list list;
    __builtin_va_start(list, text);
    print_list(WHITE, text, list);
    __builtin_va_end(list);
}

void print_colour(u8 colour, const char *text, ...) {
    __builtin_va_list list;
    __builtin_va_start(list, text);
    print_list(colour, text, list);
    __builtin_va_end(list);
}

void put_text(int screen, int x, int y, int width, u8 colour, const char *text, ...) {
    char line[WIDTH + 1];
    __builtin_va_list list;
    __builtin_va_start(list, text);
    int count = format_list(line, width + 1, text, list);
    __builtin_va_end(list);
    for (int i = 0; i < width; i++) {
        put(screen, y * WIDTH + x + i, colour << 8 | (u8) (i < count ? line[i] : ' '));
    }
}

static void read_text(char *to, u32 size, const char *prompt, int hidden) {
    u32 count = 0;
    print_colour(BRIGHT, "%s", prompt);
    for (;;) {
        int key = read_key();
        if (key == '\n') {
            break;
        }
        if (key == '\b' && count > 0) {
            count--;
            print("\b");
        } else if (key >= ' ' && key < 127 && count + 1 < size && column < WIDTH - 1) {
            to[count++] = key;
            print("%c", hidden ? '*' : key);
        }
    }
    to[count] = 0;
    print("\n");
}

void read_line(char *to, u32 size, const char *prompt) { read_text(to, size, prompt, 0); }

void read_password(char *to, u32 size, const char *prompt) { read_text(to, size, prompt, 1); }

void screen_start(void) {
    for (int i = 0; i < SCREENS; i++) {
        fill(i, 0, 0, WIDTH, HEIGHT, WHITE, ' ');
    }
    show(CONSOLE);
}
