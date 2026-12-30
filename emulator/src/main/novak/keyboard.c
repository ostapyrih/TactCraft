#include "kernel.h"

static const char plain[] = "\0\0331234567890-=\b\tqwertyuiop[]\n\0asdfghjkl;'`\0\\zxcvbnm,./\0*\0 ";
static const char shifted[] = "\0\033!@#$%^&*()_+\b\tQWERTYUIOP{}\n\0ASDFGHJKL:\"~\0|ZXCVBNM<>?\0*\0 ";
static u8 waiting[64], shift, alt, caps;
static volatile u32 first, last;

void key_typed(char c) {
    if (last - first < sizeof waiting) {
        waiting[last++ % sizeof waiting] = c;
        wake(waiting);
    }
}

static void on_key(void) {
    u8 code = in8(0x60);
    if (code == 0x2A || code == 0x36) {
        shift = 1;
    } else if (code == 0xAA || code == 0xB6) {
        shift = 0;
    } else if (code == 0x38 || code == 0xB8) {
        alt = code == 0x38;
    } else if (code == 0x3A) {
        caps ^= 1;
    } else if (alt && code == 1) {  /* Alt+Esc shows the next screen */
        show((shown() + 1) % SCREENS);
    } else if (code < sizeof plain - 1) {
        char c = shift ? shifted[code] : plain[code];
        if (caps && upper(plain[code]) != plain[code]) {
            c = shift ? plain[code] : shifted[code];
        }
        if (c == 27 && shown() != CONSOLE) {
            show(CONSOLE);
        } else if (c && shown() == CONSOLE) {
            key_typed(c);
        }
    }
}

int read_key(void) {
    WAIT_WHILE(first == last, waiting, 0);
    return waiting[first++ % sizeof waiting];
}

void keyboard_start(void) {
    while (in8(0x64) & 1) {
        in8(0x60);
    }
    listen(1, on_key);
}
