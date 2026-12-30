#include "kernel.h"

/*
 * A cassette holds one backup: block 0 is a label, then come the files, each with a block that describes it and
 * its contents in whole blocks, and a last block without a name. Directories are files without contents.
 */
#define PORT 0x230
#define PER_TURN 32
#define DEPTH 16
#define LONGEST 128

enum { PRESENT = 1, CHANGED = 2, FAILED = 8, BUSY = 16 };
enum { READ_IT = 1, WRITE_IT = 2 };
enum { NO_TAPE = 100, TAPE_ERROR, TAPE_FULL, NO_LABEL, CUT_OFF };

#define LABEL_MARK "NOVAK TAPE 1"
#define FILE_MARK "FILE"

typedef struct { char mark[12]; char server[16], volume[12]; Time time; u32 files, kib; u8 complete; } Label;
typedef struct { char mark[4]; u32 number, size; u16 time, date; u8 attributes; char path[LONGEST]; } Header;

static u8 buffer[PER_TURN * SECTOR];
static u32 at, filled, used;                                 /* next block of the tape, of `buffer` */
static const char *busy;                                     /* what the streamer does */
static Volume *volume;
static char wanted[LONGEST];
static u32 files, kib, skipped;

static const char *text_of(int error) {
    return error == NO_TAPE ? "there is no cassette in the streamer" : error == TAPE_ERROR ? "the streamer cannot do it"
            : error == TAPE_FULL ? "the cassette is full" : error == NO_LABEL ? "there is no backup on this cassette"
            : error == CUT_OFF ? "the backup ends too early" : error_text(error);
}

static int streamer(void) { return in8(PORT + 1) == 0x5A; }

/* One turn of the tape */
static int turn(int what, u32 block, u32 count) {
    int state = in8(PORT);
    if (!(state & PRESENT) || state & CHANGED) {
        return NO_TAPE;
    }
    out8(PORT + 6, count);
    if (what == WRITE_IT) {
        for (u32 i = 0; i < count * SECTOR; i++) {
            out8(PORT + 7, buffer[i]);
        }
    }
    out8(PORT + 2, block);
    out8(PORT + 3, block >> 8);
    out8(PORT + 4, block >> 16);
    out8(PORT + 5, what);
    if (in8(PORT) & FAILED) {
        return in8(PORT) & PRESENT ? TAPE_FULL : NO_TAPE;
    }
    while ((state = in8(PORT)) & BUSY) {
        sleep(1);
    }
    if (!(state & PRESENT) || state & CHANGED) {
        return NO_TAPE;
    }
    if (what == READ_IT) {
        for (u32 i = 0; i < count * SECTOR; i++) {
            buffer[i] = in8(PORT + 7);
        }
    }
    return OK;
}

static int flush(void) {
    int error = filled ? turn(WRITE_IT, at, filled) : OK;
    at += filled;
    filled = 0;
    return error;
}

/* The next block to fill, with zeros, or NULL after an error */
static u8 *next_out(int *error) {
    if (filled == PER_TURN && (*error = flush())) {
        return NULL;
    }
    memset(buffer + filled * SECTOR, 0, SECTOR);
    return buffer + filled++ * SECTOR;
}

static u8 *next_in(int *error) {
    if (used == filled) {
        if ((*error = turn(READ_IT, at, PER_TURN))) {
            *error = *error == TAPE_FULL ? CUT_OFF : *error;
            return NULL;
        }
        at += PER_TURN;
        filled = PER_TURN;
        used = 0;
    }
    return buffer + used++ * SECTOR;
}

static int read_label(Label *label) {
    out8(PORT, 0);                                           /* this is the cassette we mean */
    filled = used = 0;
    int error = turn(READ_IT, 0, 1);
    memcpy(label, buffer, sizeof *label);
    return error ? error : memcmp(label->mark, LABEL_MARK, sizeof label->mark) ? NO_LABEL : OK;
}

static int write_label(Label *label) {
    memset(buffer, 0, SECTOR);
    memcpy(buffer, label, sizeof *label);
    return turn(WRITE_IT, 0, 1);
}

static void describe(const Label *label) {
    print("  Volume %s of server %s, %u-%02u-%02u %02u:%02u\n  %u files, %u KB\n", label->volume, label->server, label->time.year,
            label->time.month, label->time.day, label->time.hour, label->time.minute, label->files, label->kib);
    if (!label->complete) {
        print_colour(YELLOW, "  This backup was never finished\n");
    }
}

/* Whether the streamer can begin something. Says why not. */
static int is_ready(void) {
    if (!streamer()) {
        print("This server has no streamer. It goes into a bay and needs the SCSI card\n");
    } else if (busy) {
        print("%s: %u files, %u KB so far\n", busy, files, kib);
    } else {
        return 1;
    }
    return 0;
}

static void finish(const char *what, int error) {
    if (error) {
        print_colour(RED, "%s stopped: %s\n", what, text_of(error));
        append_log("%s of %s stopped: %s", what, volume->name, text_of(error));
    } else {
        print_colour(GREEN, "%s of %s is complete: %u files, %u KB\n", what, volume->name, files, kib);
        append_log("%s of %s: %u files, %u KB", what, volume->name, files, kib);
    }
    if (skipped) {
        print_colour(YELLOW, "%u files were left out because somebody uses them\n", skipped);
    }
    busy = NULL;
}

/* ---- Onto the tape ---- */

static int save_file(const char *path, Entry *e) {
    int error = OK;
    u32 size = e->attributes & DIRECTORY ? 0 : e->size;
    Header *h = (Header *) next_out(&error);
    if (!h) {
        return error;
    }
    memcpy(h->mark, FILE_MARK, sizeof h->mark);
    h->number = files;
    h->size = size;
    h->time = e->time;
    h->date = e->date;
    h->attributes = e->attributes;
    copy(h->path, path, sizeof h->path);
    for (u32 from = 0; from < size; from += SECTOR) {
        u8 *block = next_out(&error);
        u32 done;
        if (!block) {
            return error;
        }
        /* A file that got shorter meanwhile ends in zeros. */
        error = file_read(volume, e, from, block, size - from < SECTOR ? size - from : SECTOR, &done);
        if (error) {
            return error;
        }
        kib += from % 1024 == 0;
    }
    files += !(e->attributes & DIRECTORY);
    return OK;
}

/* The directories above the one that is listed. The path has their names, with \ between them. */
static int save_all(void) {
    static struct { u16 cluster; u32 index; u16 length; } way[DEPTH];
    static char path[LONGEST];
    int depth = 0;
    way[0].cluster = volume->root;
    way[0].index = way[0].length = 0;
    path[0] = 0;
    for (;;) {
        Entry e;
        int error = file_list(volume, way[depth].cluster, &way[depth].index, &e);
        u32 length = way[depth].length;
        path[length] = 0;
        if (error == NO_MORE) {
            if (depth-- == 0) {
                return OK;
            }
            continue;
        }
        if (error) {
            return error;
        }
        if (length + strlen(e.name) + 2 > sizeof path) {
            skipped++;
            continue;
        }
        format(path + length, sizeof path - length, "%s%s", length ? "\\" : "", e.name);
        if ((error = save_file(path, &e))) {
            return error;
        }
        if (e.attributes & DIRECTORY && depth + 1 < DEPTH) {
            depth++;
            way[depth].cluster = e.cluster;
            way[depth].index = 0;
            way[depth].length = strlen(path);
        }
    }
}

static void backup_run(void *unused) {
    static Label label;
    (void) unused;
    memset(&label, 0, sizeof label);
    memcpy(label.mark, LABEL_MARK, sizeof label.mark);
    copy(label.server, server_name, sizeof label.server);
    copy(label.volume, volume->name, sizeof label.volume);
    label.time = now();
    out8(PORT, 0);
    int error = write_label(&label);
    at = 1;
    filled = 0;
    if (!error) {
        error = save_all();
    }
    if (!error) {
        next_out(&error);
    }
    if (!error) {
        error = flush();
    }
    if (!error) {
        label.files = files;
        label.kib = kib;
        label.complete = 1;
        error = write_label(&label);
    }
    finish("Backup", error);
}

static void start(const char *what, void (*run)(void *)) {
    files = kib = skipped = 0;
    busy = what;
    process_start("Streamer", run, NULL);
}

static Volume *mounted(const char *name) {
    Volume *v = volume_find(name);
    if (v && v->mounted) {
        return v;
    }
    print(*name ? "There is no volume %s\n" : "Say which volume, for example SYS\n", name);
    return NULL;
}

void backup_command(const char *name) {
    Label label;
    char answer[8];
    Volume *v = is_ready() ? mounted(name) : NULL;
    if (!v) {
        return;
    }
    int error = read_label(&label);
    if (error && error != NO_LABEL) {
        print_colour(RED, "%s\n", text_of(error));
        return;
    }
    if (!error) {
        print_colour(YELLOW, "The new backup replaces this one:\n");
        describe(&label);
        read_line(answer, sizeof answer, "Type YES to go on: ");
        if (!same(answer, "YES")) {
            return;
        }
    }
    volume = v;
    start("Backup", backup_run);
    print("The streamer works while the server goes on. TAPE shows how far it is\n");
}

/* ---- From the tape ---- */

static int begins(const char *text, const char *with) {
    while (*with && upper(*text) == upper(*with)) {
        text++;
        with++;
    }
    return !*with && (!*text || *text == '\\');
}

static int restore_file(const Header *from) {
    Header h = *from;                                        /* the buffer changes */
    int error = OK;
    int chosen = !*wanted || begins(h.path, wanted) || (h.attributes & DIRECTORY && begins(wanted, h.path));
    Entry e;
    u32 done;
    h.path[sizeof h.path - 1] = 0;
    if (chosen) {
        error = file_find(volume, h.path, &e);
        if (error == NOT_FOUND) {
            error = file_create(volume, h.path, h.attributes, &e);
        } else if (!error && (e.attributes ^ h.attributes) & DIRECTORY) {
            error = EXISTS;
        } else if (!error && !(e.attributes & DIRECTORY) && service_uses(volume, &e)) {
            skipped++;
            chosen = 0;
        }
    }
    for (u32 to = 0; !error && to < h.size; to += SECTOR) {
        u8 *block = next_in(&error);
        if (block && chosen) {
            error = file_write(volume, &e, to, block, h.size - to < SECTOR ? h.size - to : SECTOR, &done);
            kib += to % 1024 == 0;
        }
    }
    if (error || !chosen || h.attributes & DIRECTORY) {
        return error;
    }
    if (e.size != h.size && (error = file_resize(volume, &e, h.size))) {
        return error;
    }
    e.time = h.time;
    e.date = h.date;
    files++;
    error = file_save(volume, &e, 1);
    return error ? error : file_attributes(volume, h.path, h.attributes);
}

static void restore_run(void *unused) {
    (void) unused;
    int error = OK;
    at = 1;
    filled = used = 0;
    for (;;) {
        Header *h = (Header *) next_in(&error);
        if (error || !h->mark[0]) {
            break;
        }
        error = memcmp(h->mark, FILE_MARK, sizeof h->mark) ? CUT_OFF : restore_file(h);
        if (error) {
            break;
        }
    }
    if (!error && !files && !skipped) {
        error = NOT_FOUND;
    }
    if (volume == &volumes[0]) {
        users_merge();
    }
    finish("Restore", error);
}

/* RESTORE SYS, RESTORE SYS:PUBLIC\GAMES */
void restore_command(char *path) {
    Label label;
    char *rest = path;
    if (!is_ready()) {
        return;
    }
    while (*rest && *rest != ':') {
        rest++;
    }
    if (*rest) {
        *rest++ = 0;
    }
    while (*rest == '\\' || *rest == '/') {
        rest++;
    }
    Volume *v = mounted(path);
    int error = v ? read_label(&label) : OK;
    if (error) {
        print_colour(RED, "%s\n", text_of(error));
    }
    if (!v || error) {
        return;
    }
    describe(&label);
    if (!same(label.volume, v->name)) {
        print_colour(YELLOW, "That was another volume. Its files go to %s\n", v->name);
    }
    copy(wanted, rest, sizeof wanted);
    for (char *c = wanted; *c; c++) {
        *c = *c == '/' ? '\\' : *c;
    }
    char answer[8];
    read_line(answer, sizeof answer, "Files with the same names are replaced. Type YES to go on: ");
    if (same(answer, "YES")) {
        volume = v;
        start("Restore", restore_run);
        print("The streamer works while the server goes on. TAPE shows how far it is\n");
    }
}

void tape_command(void) {
    Label label;
    if (is_ready()) {
        int error = read_label(&label);
        if (error) {
            print("%s\n", text_of(error));
        } else {
            describe(&label);
        }
    }
}
