#include "kernel.h"

/*
 * Letters are text files in SYS:MAIL\NAME, which only NAME can open. Nobody else writes there but the server, so the
 * name behind From: is always the true one. A letter that was not read yet has the attribute ARCHIVE.
 */
#define LETTERS 100
#define PAGE 9
#define LONGEST (64 * 1024)

static Lock posting;

/* The supervisor has a longer name than a directory can have. */
static void box_of(int user, char *path, u32 size) {
    char name[9];
    copy(name, user_name(user), sizeof name);
    format(path, size, "MAIL\\%s", name);
}

int mail_box(int user) {
    char path[32];
    Entry e;
    box_of(user, path, sizeof path);
    int error = file_find(&volumes[0], path, &e);
    if (error == NOT_FOUND) {
        error = file_create(&volumes[0], path, DIRECTORY, &e);
    }
    if (!error && !(right_of(user, 0, path) & WRITE) && !right_set(user, 0, path, READ | WRITE)) {
        error = FULL;
    }
    return error;
}

static u32 number_of(const Entry *e) {         /* 0 when it is not a letter */
    u32 number = 0, i = 0;
    for (; e->name[i] >= '0' && e->name[i] <= '9'; i++) {
        number = number * 10 + e->name[i] - '0';
    }
    return i == 8 && same(e->name + 8, ".MSG") ? number : 0;
}

/* How many letters there are and how many of them are new. Returns the largest number among their names. */
static u32 look_through(int user, u32 *all, u32 *fresh) {
    char path[32];
    Entry box, e;
    u32 index = 0, largest = 0;
    *all = *fresh = 0;
    box_of(user, path, sizeof path);
    if (file_find(&volumes[0], path, &box)) {
        return 0;
    }
    while (!file_list(&volumes[0], box.cluster, &index, &e)) {
        u32 number = number_of(&e);
        if (number) {
            ++*all;
            *fresh += (e.attributes & ARCHIVE) != 0;
            largest = number > largest ? number : largest;
        }
    }
    return largest;
}

/* What stands behind "From:    " and so on in line number `line` of a letter. */
static void header(const char *text, int line, char *to, u32 size) {
    while (line > 0 && *text) {
        line -= *text++ == '\n';
    }
    u32 n = 0;
    for (text += strlen(text) < 9 ? strlen(text) : 9; *text >= ' ' && n < size - 1; ) {
        to[n++] = *text++;
    }
    to[n] = 0;
}

/*
 * The newest letters before number `before` (0: of all), newest first: a byte with how many letters there are, one with
 * how many are new, then for each its 8 digits, * or a blank, and a line of text with a zero behind it.
 */
u32 mail_list(int user, u32 before, char *to, u32 size) {
    struct { u32 number; Entry file; } page[PAGE];
    char path[32], text[257], from[NAME], date[17], subject[49];
    Entry box, e;
    u32 index = 0, count = 0, at = 2, all, fresh;
    look_through(user, &all, &fresh);
    to[0] = all;
    to[1] = fresh;
    box_of(user, path, sizeof path);
    if (file_find(&volumes[0], path, &box)) {
        return at;
    }
    while (!file_list(&volumes[0], box.cluster, &index, &e)) {
        u32 number = number_of(&e);
        if (number && (!before || number < before)) {
            u32 i = count < PAGE ? count++ : PAGE;
            for (; i > 0 && page[i - 1].number < number; i--) {
                if (i < PAGE) {
                    page[i] = page[i - 1];
                }
            }
            if (i < PAGE) {
                page[i].number = number;
                page[i].file = e;
            }
        }
    }
    for (u32 i = 0; i < count && at + 90 < size; i++) {
        u32 done = 0;
        file_read(&volumes[0], &page[i].file, 0, text, sizeof text - 1, &done);
        text[done] = 0;
        header(text, 0, from, sizeof from);
        header(text, 2, date, sizeof date);
        header(text, 3, subject, sizeof subject);
        at += format(to + at, size - at, "%08u%c%-10s %s  %s", page[i].number, page[i].file.attributes & ARCHIVE ? '*' : ' ', from, date, subject) + 1;
    }
    return at;
}

u32 mail_new(int user) {
    u32 all, fresh;
    look_through(user, &all, &fresh);
    return fresh;
}

static int post(int from, int to, const char *subject, Volume *v, Entry *text) {
    static char part[1024];
    char box[32], path[48], name[48];
    Entry letter;
    Time t = now();
    u32 all, fresh, done, at = 0;
    int error = mail_box(to);
    if (error) {
        return error;
    }
    u32 number = look_through(to, &all, &fresh) + 1;
    if (all >= LETTERS) {
        return FULL;
    }
    box_of(to, box, sizeof box);
    format(path, sizeof path, "%s\\%08u.TMP", box, number);
    file_delete(&volumes[0], path);            /* of a server that was switched off in the middle */
    error = file_create(&volumes[0], path, ARCHIVE, &letter);
    u32 count = format(part, sizeof part, "From:    %s\r\nTo:      %s\r\nDate:    %u-%02u-%02u %02u:%02u\r\nSubject: %s\r\n\r\n",
            user_name(from), user_name(to), t.year, t.month, t.day, t.hour, t.minute, subject);
    while (!error && count) {
        error = file_write(&volumes[0], &letter, letter.size, part, count, &done);
        if (!error) {
            error = file_read(v, text, at, part, sizeof part, &count);
            at += count;
        }
    }
    if (!error) {
        error = file_save(&volumes[0], &letter, 0);
    }
    if (!error) {                              /* only now it is a letter */
        format(name, sizeof name, "%s\\%08u.MSG", box, number);
        error = file_rename(&volumes[0], path, name);
    }
    if (error) {
        file_save(&volumes[0], &letter, 0);
        file_delete(&volumes[0], path);
    }
    return error;
}

/* To EVERYONE means to all but the one who writes, and a full box of one of them does not stop the others. */
int mail_post(int from, int to, const char *subject, Volume *v, Entry *text) {
    int error = OK;
    if (text->size > LONGEST) {
        return FULL;
    }
    take(&posting);
    if (to != EVERYONE) {
        error = post(from, to, subject, v, text);
    } else {
        for (int i = 0; i < USERS; i++) {
            if (users[i].used && i != from) {
                int one = post(from, i, subject, v, text);
                error = one ? one : error;
            }
        }
    }
    release(&posting);
    return error;
}
