#include "kernel.h"

static u8 cmos(u8 index) {
    out8(0x70, index);
    u8 value = in8(0x71);
    return (value >> 4) * 10 + (value & 15);
}

Time now(void) {
    Time t;
    do {
        t.second = cmos(0);
        t.minute = cmos(2);
        t.hour = cmos(4);
        t.day = cmos(7);
        t.month = cmos(8);
        t.year = cmos(0x32) * 100 + cmos(9);
    } while (t.second != cmos(0));
    return t;
}

void restart(void) {
    out8(0x64, 0xFE);
    stop();
}

void stop(void) {
    for (;;) {
        __asm__ volatile("cli; hlt");
    }
}
