#include "kernel.h"

void *memcpy(void *to, const void *from, u32 count) {
    void *d = to;
    u32 words = count / 4;
    __asm__ volatile("rep movsl" : "+D"(d), "+S"(from), "+c"(words) : : "memory");
    count &= 3;
    __asm__ volatile("rep movsb" : "+D"(d), "+S"(from), "+c"(count) : : "memory");
    return to;
}

void *memset(void *to, int value, u32 count) {
    void *d = to;
    __asm__ volatile("rep stosb" : "+D"(d), "+c"(count) : "a"(value) : "memory");
    return to;
}

int memcmp(const void *a, const void *b, u32 count) {
    const u8 *x = a, *y = b;
    for (; count > 0; count--, x++, y++) {
        if (*x != *y) {
            return *x - *y;
        }
    }
    return 0;
}

u32 strlen(const char *s) {
    u32 n = 0;
    while (s[n]) {
        n++;
    }
    return n;
}

char upper(char c) { return c >= 'a' && c <= 'z' ? c - 32 : c; }

int same(const char *a, const char *b) {
    while (*a && upper(*a) == upper(*b)) {
        a++;
        b++;
    }
    return upper(*a) == upper(*b);
}

void copy(char *to, const char *from, u32 size) {
    while (size > 1 && *from) {
        *to++ = *from++;
        size--;
    }
    *to = 0;
}

int format_list(char *to, u32 size, const char *text, __builtin_va_list list) {
    char *start = to, *end = to + size - 1;
    for (; *text; text++) {
        if (*text != '%') {
            if (to < end) {
                *to++ = *text;
            }
            continue;
        }
        int left = 0, width = 0, count = 0;
        char pad = ' ', digits[12];
        const char *value = digits;
        text++;
        if (*text == '-') {
            left = 1;
            text++;
        }
        if (*text == '0') {
            pad = '0';
        }
        while (*text >= '0' && *text <= '9') {
            width = width * 10 + *text++ - '0';
        }
        if (*text == 's') {
            value = __builtin_va_arg(list, const char *);
            count = strlen(value);
        } else if (*text == 'c' || *text == '%') {
            digits[0] = *text == '%' ? '%' : (char) __builtin_va_arg(list, int);
            count = 1;
        } else {
            u32 n = __builtin_va_arg(list, u32), base = *text == 'x' ? 16 : 10;
            char *p = digits + sizeof digits;
            do {
                *--p = "0123456789ABCDEF"[n % base];
                n /= base;
            } while (n);
            value = p;
            count = digits + sizeof digits - p;
        }
        for (int i = count; !left && i < width; i++) {
            if (to < end) {
                *to++ = pad;
            }
        }
        for (int i = 0; i < count; i++) {
            if (to < end) {
                *to++ = value[i];
            }
        }
        for (int i = count; left && i < width; i++) {
            if (to < end) {
                *to++ = ' ';
            }
        }
    }
    *to = 0;
    return to - start;
}

int format(char *to, u32 size, const char *text, ...) {
    __builtin_va_list list;
    __builtin_va_start(list, text);
    int count = format_list(to, size, text, list);
    __builtin_va_end(list);
    return count;
}
