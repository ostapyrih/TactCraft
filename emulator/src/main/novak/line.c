#include "kernel.h"

/* The console on a terminal: what is printed goes there too, and what somebody types there counts as typed here. */
#define SPEED 12                                             /* 9600 baud */

static const u16 ports[] = {0x3F8, 0x2F8, 0x3E8, 0x2E8};
static const u8 interrupts[] = {4, 3, 4, 3};
static u8 out[8192], colour_there;
static volatile u32 first, last;                             /* of what waits in `out` */
static volatile u16 port;                                    /* 0: no terminal */

/* Only while interrupts cannot come */
static void pump(void) {
    if (port && in8(port + 5) & 0x20) {
        for (int i = 0; i < 16 && first != last; i++) {
            out8(port, out[first++ % sizeof out]);
        }
    }
}

static void on_line(void) {
    while (port && !(in8(port + 2) & 1)) {                   /* the line stays up until nothing is left */
        while (in8(port + 5) & 1) {
            u8 c = in8(port);
            if (c == '\r' || c == '\b' || c == 127 || c >= ' ') {
                key_typed(c == '\r' ? '\n' : c == 127 ? '\b' : c);
            }
        }
        in8(port + 6);
        pump();
    }
}

static void add(const char *text) {
    for (; *text; text++) {
        if (last - first < sizeof out) {
            out[last % sizeof out] = *text;
            last++;
        }
    }
    __asm__ volatile("cli");
    pump();
    __asm__ volatile("sti");
}

void line_clear(void) {
    if (port) {
        add("\033[0m\033[2J\033[H");
        colour_there = WHITE;
    }
}

void line_put(u8 colour, char c) {
    char text[8];
    if (!port) {
        return;
    }
    if (colour != colour_there && c != '\n') {
        colour_there = colour;
        add(colour == WHITE ? "\033[0m" : colour == BRIGHT ? "\033[0;1m" : colour == GREEN ? "\033[0;1;32m" : colour == RED ? "\033[0;1;31m" : "\033[0;1;33m");
    }
    text[0] = c;
    text[1] = 0;
    add(c == '\n' ? "\r\n" : c == '\b' ? "\b \b" : text);
}

static void close_line(void) {
    if (port) {
        out8(port + 1, 0);
        out8(port + 4, 0);
        port = 0;
    }
}

/* CONSOLE COM1, CONSOLE OFF */
void line_command(const char *name) {
    char com[] = "COM1";
    if (same(name, "OFF")) {
        close_line();
        print("The console is only here now\n");
        return;
    }
    for (u32 i = 0; i < COUNT(ports); i++, com[3]++) {
        if (!same(name, com)) {
            continue;
        }
        u16 next = ports[i];
        out8(next + 7, 0x5A);
        if (in8(next + 7) != 0x5A) {
            print("This server has no %s\n", com);
            return;
        }
        if (card.loaded && card.irq == interrupts[i]) {
            print("The network card uses the interrupt of %s\n", com);
            return;
        }
        close_line();
        out8(next + 3, 0x80);
        out8(next, SPEED);
        out8(next + 1, 0);
        out8(next + 3, 3);
        out8(next + 2, 7);
        first = last = 0;
        port = next;
        listen(interrupts[i], on_line);
        out8(next + 4, 0x0B);
        out8(next + 1, 3);
        line_clear();
        print("The console is also at %s now, 9600 baud\n", com);
        return;
    }
    print(port ? "The console is also on a terminal. CONSOLE OFF ends that\n" : "CONSOLE COM1 shows it on a terminal at this port, too\n");
}
