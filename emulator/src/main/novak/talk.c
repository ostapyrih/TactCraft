#include "kernel.h"

/* The last things that were said, in all rooms together. Clients ask for what came after the number they know. */
#define LINES 128
#define LINE 100

typedef struct { u32 number; char room[NAME], text[LINE]; } Line;
static Line lines[LINES];
static u32 last;

void talk_say(const char *room, const char *text, ...) {
    Line *line = &lines[++last % LINES];
    line->number = last;
    copy(line->room, room, NAME);
    __builtin_va_list list;
    __builtin_va_start(list, text);
    format_list(line->text, LINE, text, list);
    __builtin_va_end(list);
    for (char *c = line->text; *c; c++) {      /* nobody may clear the screens of the others */
        if ((u8) *c < ' ') {
            *c = ' ';
        }
    }
}

/* Texts with a zero behind each, as many as fit. Returns how many bytes, and in known the last number looked at. */
u32 talk_listen(const char *room, u32 *known, char *to, u32 size) {
    u32 count = 0;
    if (*known > last) {                       /* from before the server was started again */
        *known = 0;
    }
    u32 next = last > LINES && *known < last - LINES ? last - LINES + 1 : *known + 1;
    for (; next <= last; next++) {
        Line *line = &lines[next % LINES];
        if (same(line->room, room)) {
            u32 length = strlen(line->text) + 1;
            if (count + length > size) {
                break;
            }
            memcpy(to + count, line->text, length);
            count += length;
        }
    }
    *known = next - 1;
    return count;
}
