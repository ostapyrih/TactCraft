#include "kernel.h"

#define LAST 0xFFF8
#define ENTRY 32
#define TRY(expression) do { int problem = (expression); if (problem) { return problem; } } while (0)

typedef struct {
    char name[11];
    u8 attributes, reserved[10];
    u16 time, date, cluster;
    u32 size;
} Raw;

Volume volumes[VOLUMES] = {{.name = "SYS", .disk = 0}, {.name = "VOL1", .disk = 1}};
static Lock log_lock;

const char *error_text(int error) {
    static const char *const texts[] = {"no error", "file not found", "path not found", "access denied", "volume is full", "file exists",
            "bad file name", "disk error", "volume is not mounted", "no more files", "directory is not empty", "file is in use"};
    return texts[error];
}

/* ---- The chain of clusters ---- */

static u32 sector_of(Volume *v, u16 cluster) { return v->data + (cluster - 2) * v->per_cluster; }

static int is_cluster(Volume *v, u16 cluster) { return cluster >= 2 && cluster < v->clusters + 2; }

static int next_cluster(Volume *v, u16 cluster, u16 *next) {
    TRY(disk_read(v->disk, v->fat + cluster / 256, cluster % 256 * 2, next, 2));
    return is_cluster(v, *next) || *next >= LAST ? OK : DISK_ERROR;
}

static int set_next(Volume *v, u16 cluster, u16 next) {
    for (int i = 0; i < v->fats; i++) {
        TRY(disk_write(v->disk, v->fat + i * v->fat_size + cluster / 256, cluster % 256 * 2, &next, 2));
    }
    return OK;
}

/* Takes a free cluster and hangs it on the one before, unless that is 0. */
static int add_cluster(Volume *v, u16 before, u16 *added) {
    for (u32 i = 0; i < v->clusters; i++) {
        u16 cluster = v->next_free, next;
        v->next_free = cluster + 1u < v->clusters + 2 ? cluster + 1 : 2;
        TRY(disk_read(v->disk, v->fat + cluster / 256, cluster % 256 * 2, &next, 2));
        if (next == 0) {
            TRY(set_next(v, cluster, 0xFFFF));
            v->free--;
            *added = cluster;
            return before ? set_next(v, before, cluster) : OK;
        }
    }
    return FULL;
}

static int clear_cluster(Volume *v, u16 cluster) {
    for (int i = 0; i < v->per_cluster; i++) {
        TRY(disk_write(v->disk, sector_of(v, cluster) + i, 0, NULL, SECTOR));
    }
    return OK;
}

/* ---- Directories ---- */

/* The sectors of a directory one after another. Directory 0 is the top of the disk, which has a fixed size. */
typedef struct { u16 cluster; u32 index, sector; } Walk;

static int walk(Volume *v, Walk *w) {
    if (w->cluster == 0) {
        w->sector = v->top + w->index;
        return w->index++ < v->top_sectors ? OK : NOT_FOUND;
    }
    if (w->index == v->per_cluster) {
        u16 next;
        TRY(next_cluster(v, w->cluster, &next));
        if (next >= LAST) {
            return NOT_FOUND;
        }
        w->cluster = next;
        w->index = 0;
    }
    w->sector = sector_of(v, w->cluster) + w->index++;
    return OK;
}

static void describe(const Raw *raw, u32 sector, u16 offset, Entry *e) {
    char *to = e->name;
    for (int i = 0; i < 11; i++) {
        if (i == 8 && raw->name[8] != ' ') {
            *to++ = '.';
        }
        if (raw->name[i] != ' ') {
            *to++ = raw->name[i];
        }
    }
    *to = 0;
    e->attributes = raw->attributes;
    e->time = raw->time;
    e->date = raw->date;
    e->cluster = raw->cluster;
    e->size = e->valid = raw->size;
    e->near_index = 0;
    e->near_cluster = raw->cluster;
    e->sector = sector;
    e->offset = offset;
}

static int find_in(Volume *v, u16 directory, const char *name, Entry *found) {
    Walk w = {directory, 0, 0};
    for (;;) {
        TRY(walk(v, &w));
        for (u32 at = 0; at < SECTOR; at += ENTRY) {
            Raw raw;
            TRY(disk_read(v->disk, w.sector, at, &raw, ENTRY));
            if (raw.name[0] == 0) {
                return NOT_FOUND;
            }
            if (memcmp(raw.name, name, 11) == 0 && !(raw.attributes & LABEL)) {
                describe(&raw, w.sector, at, found);
                return OK;
            }
        }
    }
}

/* Cuts the next name off a path and fills it up with spaces, as directories have it. */
static int cut_name(const char **path, char *name) {
    const char *p = *path;
    int at = 0, most = 8;
    memset(name, ' ', 11);
    for (; *p && *p != '/' && *p != '\\'; p++) {
        if (*p == '.' && most == 8 && at > 0) {
            at = 8;
            most = 11;
            continue;
        }
        u8 c = upper(*p);
        if (at == most || c <= ' ' || c == 0xE5) {
            return BAD_NAME;
        }
        for (const char *bad = "\"*+,.:;<=>?[]|"; *bad; bad++) {
            if (c == *bad) {
                return BAD_NAME;
            }
        }
        name[at++] = c;
    }
    while (*p == '/' || *p == '\\') {
        p++;
    }
    *path = p;
    return name[0] == ' ' ? BAD_NAME : OK;
}

/* Goes to the directory that holds the last name of a path. */
static int go_to(Volume *v, const char *path, u16 *directory, char *name) {
    if (!v->mounted) {
        return NOT_MOUNTED;
    }
    while (*path == '/' || *path == '\\') {
        path++;
    }
    *directory = path == startup_path ? 0 : v->root;
    for (;;) {
        TRY(cut_name(&path, name));
        if (!*path) {
            return OK;
        }
        Entry e;
        int error = find_in(v, *directory, name, &e);
        if (error || !(e.attributes & DIRECTORY)) {
            return error == DISK_ERROR ? error : NO_PATH;
        }
        *directory = e.cluster;
    }
}

static void stamp(Raw *raw) {
    Time t = now();
    raw->time = t.hour << 11 | t.minute << 5 | t.second / 2;
    raw->date = (t.year - 1980) << 9 | t.month << 5 | t.day;
}

static int save_entry(Volume *v, Entry *file, int stamped) {
    Raw raw;
    TRY(disk_read(v->disk, file->sector, file->offset, &raw, ENTRY));
    raw.cluster = file->cluster;
    raw.size = file->size;
    raw.attributes |= ARCHIVE;
    if (stamped) {
        raw.time = file->time;
        raw.date = file->date;
    } else {
        stamp(&raw);
        file->time = raw.time;
        file->date = raw.date;
    }
    return disk_write(v->disk, file->sector, file->offset, &raw, ENTRY);
}

static int free_chain(Volume *v, u16 cluster) {
    while (is_cluster(v, cluster)) {
        u16 next;
        TRY(disk_read(v->disk, v->fat + cluster / 256, cluster % 256 * 2, &next, 2));
        TRY(set_next(v, cluster, 0));
        v->free++;
        if (cluster < v->next_free) {
            v->next_free = cluster;
        }
        cluster = next;
    }
    return OK;
}

/* A place for a new entry. A directory that is full gets longer, but not the top of the disk. */
static int free_entry(Volume *v, u16 directory, u32 *sector, u32 *offset) {
    Walk w = {directory, 0, 0};
    int error;
    while ((error = walk(v, &w)) == OK) {
        for (u32 at = 0; at < SECTOR; at += ENTRY) {
            u8 c;
            TRY(disk_read(v->disk, w.sector, at, &c, 1));
            if (c == 0 || c == 0xE5) {
                *sector = w.sector;
                *offset = at;
                return OK;
            }
        }
    }
    if (error != NOT_FOUND || directory == 0) {
        return error == NOT_FOUND ? FULL : error;
    }
    u16 added;
    TRY(add_cluster(v, 0, &added));
    TRY(clear_cluster(v, added));
    TRY(set_next(v, w.cluster, added));
    *sector = sector_of(v, added);
    *offset = 0;
    return OK;
}

static int create(Volume *v, const char *path, u8 attributes, Entry *made) {
    u16 directory;
    char name[11];
    TRY(go_to(v, path, &directory, name));
    int error = find_in(v, directory, name, made);
    if (error != NOT_FOUND) {
        return error ? error : EXISTS;
    }
    u32 sector, offset;
    Raw raw;
    TRY(free_entry(v, directory, &sector, &offset));
    memset(&raw, 0, sizeof raw);
    memcpy(raw.name, name, 11);
    raw.attributes = attributes;
    stamp(&raw);
    if (attributes & DIRECTORY) {
        TRY(add_cluster(v, 0, &raw.cluster));
        TRY(clear_cluster(v, raw.cluster));
        Raw dots = raw;
        memcpy(dots.name, ".          ", 11);
        TRY(disk_write(v->disk, sector_of(v, raw.cluster), 0, &dots, ENTRY));
        dots.name[1] = '.';
        dots.cluster = directory;
        TRY(disk_write(v->disk, sector_of(v, raw.cluster), ENTRY, &dots, ENTRY));
    }
    describe(&raw, sector, offset, made);
    return disk_write(v->disk, sector, offset, &raw, ENTRY);
}

/* ---- Files ---- */

/* The cluster at an index of a file. With `longer` the file gets those that are missing. */
static int cluster_at(Volume *v, Entry *file, u32 index, int longer, u16 *cluster) {
    if (file->cluster == 0) {
        if (!longer) {
            return DISK_ERROR;
        }
        TRY(add_cluster(v, 0, &file->cluster));
        file->near_index = 0;
        file->near_cluster = file->cluster;
    }
    if (index < file->near_index || file->near_cluster == 0) {
        file->near_index = 0;
        file->near_cluster = file->cluster;
    }
    while (file->near_index < index) {
        u16 next;
        TRY(next_cluster(v, file->near_cluster, &next));
        if (next >= LAST) {
            if (!longer) {
                return DISK_ERROR;
            }
            TRY(add_cluster(v, file->near_cluster, &next));
        }
        file->near_cluster = next;
        file->near_index++;
    }
    *cluster = file->near_cluster;
    return OK;
}

/* Reads into `to`, or writes: `from`, or zeros when that is NULL, too. */
static int move(Volume *v, Entry *file, u32 at, u8 *to, const u8 *from, u32 count, u32 *done) {
    u32 size = v->per_cluster * SECTOR;
    *done = 0;
    while (*done < count) {
        u16 cluster;
        TRY(cluster_at(v, file, at / size, !to, &cluster));
        u32 offset = at % SECTOR, sector = sector_of(v, cluster) + at % size / SECTOR;
        u32 part = SECTORS_PER_BLOCK - sector % SECTORS_PER_BLOCK, left = v->per_cluster - at % size / SECTOR;
        part = (part < left ? part : left) * SECTOR - offset;
        if (part > count - *done) {
            part = count - *done;
        }
        TRY(to ? disk_read(v->disk, sector, offset, to + *done, part) : disk_write(v->disk, sector, offset, from ? from + *done : NULL, part));
        at += part;
        *done += part;
    }
    return OK;
}

int file_read(Volume *v, Entry *file, u32 at, void *to, u32 count, u32 *done) {
    *done = 0;
    if (file->attributes & DIRECTORY) {
        return DENIED;
    }
    if (at >= file->size) {
        return OK;
    }
    take(&v->lock);
    count = count < file->size - at ? count : file->size - at;
    u32 real = at >= file->valid ? 0 : count < file->valid - at ? count : file->valid - at;
    int error = !v->mounted ? NOT_MOUNTED : move(v, file, at, to, NULL, real, done);
    if (!error) {
        memset((u8 *) to + real, 0, count - real);
        *done = count;
    }
    release(&v->lock);
    return error;
}

/* Zeros up to a position, so that nobody sees what others deleted. */
static int fill_up(Volume *v, Entry *file, u32 until) {
    u32 done;
    if (until <= file->valid) {
        return OK;
    }
    int error = move(v, file, file->valid, NULL, NULL, until - file->valid, &done);
    file->valid += done;
    if (file->size < file->valid) {
        file->size = file->valid;
    }
    return error;
}

int file_fill(Volume *v, Entry *file) {
    take(&v->lock);
    int error = v->mounted ? fill_up(v, file, file->size) : NOT_MOUNTED;
    release(&v->lock);
    return error;
}

int file_write(Volume *v, Entry *file, u32 at, const void *from, u32 count, u32 *done) {
    *done = 0;
    if (file->attributes & (DIRECTORY | READ_ONLY)) {
        return DENIED;
    }
    take(&v->lock);
    if (!v->mounted) {
        release(&v->lock);
        return NOT_MOUNTED;
    }
    int error = fill_up(v, file, at);
    if (!error) {
        error = move(v, file, at, NULL, from, count, done);
    }
    if (*done && at + *done > file->valid) {
        file->valid = at + *done;
    }
    if (file->size < file->valid) {
        file->size = file->valid;
    }
    release(&v->lock);
    return error;
}

int file_save(Volume *v, Entry *file, int stamped) {
    take(&v->lock);
    int error = v->mounted ? save_entry(v, file, stamped) : NOT_MOUNTED;
    release(&v->lock);
    return error;
}

static int resize(Volume *v, Entry *file, u32 size) {
    u32 per = v->per_cluster * SECTOR;
    if (size > file->size) {
        u16 last;
        if ((size - 1) / per - (file->size ? (file->size - 1) / per : 0) > v->free) {
            return FULL;
        }
        TRY(cluster_at(v, file, (size - 1) / per, 1, &last));
        file->size = size;
        return OK;
    }
    if (size == 0) {
        u16 first = file->cluster;
        file->cluster = file->near_cluster = 0;
        file->near_index = 0;
        file->size = file->valid = 0;
        TRY(save_entry(v, file, 0));
        return free_chain(v, first);
    }
    if (size < file->size) {
        u16 last, next;
        TRY(cluster_at(v, file, (size - 1) / per, 0, &last));
        TRY(next_cluster(v, last, &next));
        file->size = size;
        file->valid = file->valid < size ? file->valid : size;
        TRY(set_next(v, last, 0xFFFF));
        TRY(free_chain(v, next));
    }
    return save_entry(v, file, 0);
}

int file_resize(Volume *v, Entry *file, u32 size) {
    take(&v->lock);
    int error = v->mounted ? resize(v, file, size) : NOT_MOUNTED;
    release(&v->lock);
    return error;
}

/* The next entry of a directory that is a file or directory, not . or .. */
static int list(Volume *v, u16 directory, u32 *index, Entry *next) {
    Walk w = {directory, 0, 0};
    u32 at = *index * ENTRY;
    for (;;) {
        int error = walk(v, &w);
        if (error) {
            return error == NOT_FOUND ? NO_MORE : error;
        }
        for (; at < SECTOR; at += ENTRY) {
            Raw raw;
            TRY(disk_read(v->disk, w.sector, at, &raw, ENTRY));
            if (raw.name[0] == 0) {
                return NO_MORE;
            }
            ++*index;
            if ((u8) raw.name[0] != 0xE5 && raw.name[0] != '.' && !(raw.attributes & LABEL)) {
                describe(&raw, w.sector, at, next);
                return OK;
            }
        }
        at -= SECTOR;
    }
}

int file_list(Volume *v, u16 directory, u32 *index, Entry *next) {
    take(&v->lock);
    int error = v->mounted ? list(v, directory, index, next) : NOT_MOUNTED;
    release(&v->lock);
    return error;
}

static int remove(Volume *v, const char *path) {
    u16 directory;
    char name[11];
    Entry e, inside;
    TRY(go_to(v, path, &directory, name));
    TRY(find_in(v, directory, name, &e));
    if (e.attributes & READ_ONLY) {
        return DENIED;
    }
    if (e.attributes & DIRECTORY) {
        u32 index = 0;
        int error = list(v, e.cluster, &index, &inside);
        if (error != NO_MORE) {
            return error ? error : NOT_EMPTY;
        }
    }
    u8 gone = 0xE5;
    TRY(disk_write(v->disk, e.sector, e.offset, &gone, 1));
    return free_chain(v, e.cluster);
}

int file_delete(Volume *v, const char *path) {
    take(&v->lock);
    int error = remove(v, path);
    release(&v->lock);
    return error;
}

static int rename(Volume *v, const char *from, const char *to) {
    u16 before, after;
    char old[11], new[11];
    Entry e, other;
    u32 sector, offset;
    Raw raw;
    TRY(go_to(v, from, &before, old));
    TRY(find_in(v, before, old, &e));
    TRY(go_to(v, to, &after, new));
    int error = find_in(v, after, new, &other);
    if (error != NOT_FOUND) {
        return error ? error : EXISTS;
    }
    TRY(disk_read(v->disk, e.sector, e.offset, &raw, ENTRY));
    memcpy(raw.name, new, 11);
    if (before == after) {
        return disk_write(v->disk, e.sector, e.offset, &raw, ENTRY);
    }
    if (e.attributes & DIRECTORY) {     /* not into itself */
        for (u16 up = after; up != 0; ) {
            if (up == e.cluster) {
                return DENIED;
            }
            TRY(disk_read(v->disk, sector_of(v, up), ENTRY + 26, &up, 2));
        }
    }
    TRY(free_entry(v, after, &sector, &offset));
    TRY(disk_write(v->disk, sector, offset, &raw, ENTRY));
    if (e.attributes & DIRECTORY) {
        TRY(disk_write(v->disk, sector_of(v, e.cluster), ENTRY + 26, &after, 2));
    }
    u8 gone = 0xE5;
    return disk_write(v->disk, e.sector, e.offset, &gone, 1);
}

int file_rename(Volume *v, const char *from, const char *to) {
    take(&v->lock);
    int error = rename(v, from, to);
    release(&v->lock);
    return error;
}

int file_attributes(Volume *v, const char *path, u8 attributes) {
    Entry e;
    int error = file_find(v, path, &e);
    if (!error) {
        u8 value = (e.attributes & DIRECTORY) | (attributes & (READ_ONLY | HIDDEN | SYSTEM | ARCHIVE));
        take(&v->lock);
        error = v->mounted ? disk_write(v->disk, e.sector, e.offset + 11, &value, 1) : NOT_MOUNTED;
        release(&v->lock);
    }
    return error;
}

int file_replace(Volume *v, const char *path, const void *text, u32 count) {
    Entry file;
    u32 done;
    int error = file_find(v, path, &file);
    if (error == NOT_FOUND) {
        error = file_create(v, path, ARCHIVE, &file);
    }
    if (!error) {
        error = file_write(v, &file, 0, text, count, &done);
    }
    if (!error) {
        error = file_save(v, &file, 0);
    }
    return error || file.size == count ? error : file_resize(v, &file, count);
}

int file_find(Volume *v, const char *path, Entry *found) {
    u16 directory;
    char name[11];
    take(&v->lock);
    int error = go_to(v, path, &directory, name);
    if (!error) {
        error = find_in(v, directory, name, found);
    }
    release(&v->lock);
    return error;
}

int file_create(Volume *v, const char *path, u8 attributes, Entry *made) {
    take(&v->lock);
    int error = create(v, path, attributes, made);
    release(&v->lock);
    return error;
}

/* ---- Volumes ---- */

Volume *volume_find(const char *name) {
    for (int i = 0; i < VOLUMES; i++) {
        if (same(volumes[i].name, name)) {
            return &volumes[i];
        }
    }
    return NULL;
}

int volume_mount(int number) {
    Volume *v = &volumes[number];
    HardDisk *disk = &disks[v->disk];
    u8 b[SECTOR];
    if (!disk->count) {
        return NOT_FOUND;
    }
    TRY(disk_read(v->disk, disk->first, 0, b, SECTOR));
    u32 total = b[19] | b[20] << 8;
    if (total == 0) {
        memcpy(&total, b + 32, 4);
    }
    v->per_cluster = b[13];
    v->fats = b[16];
    v->fat = disk->first + (b[14] | b[15] << 8);
    v->fat_size = b[22] | b[23] << 8;
    v->top = v->fat + v->fats * v->fat_size;
    v->top_sectors = (b[17] | b[18] << 8) * ENTRY / SECTOR;
    v->data = v->top + v->top_sectors;
    if (b[510] != 0x55 || b[11] != 0 || b[12] != 2 || !v->per_cluster || !v->fat_size || total > disk->count) {
        return DISK_ERROR;
    }
    v->clusters = (total - (v->data - disk->first)) / v->per_cluster;
    if (v->clusters < 4085 || v->clusters > 65524) {
        return DISK_ERROR;              /* FAT12 or FAT32 */
    }
    v->free = 0;
    v->next_free = 0;
    for (u32 at = 0; at < v->clusters + 2; at += 256) {
        u16 part[256];
        TRY(disk_read(v->disk, v->fat + at / 256, 0, part, SECTOR));
        for (u32 i = 0; i < 256 && at + i < v->clusters + 2; i++) {
            if (part[i] == 0) {
                v->free++;
                if (!v->next_free) {
                    v->next_free = at + i;
                }
            }
        }
    }
    if (!v->next_free) {
        v->next_free = 2;
    }
    v->root = 0;
    v->mounted = 1;
    return OK;
}

void append_log(const char *text, ...) {
    char line[160];
    Time t = now();
    int count = format(line, sizeof line, "%u-%02u-%02u %02u:%02u:%02u  ", t.year, t.month, t.day, t.hour, t.minute, t.second);
    __builtin_va_list list;
    __builtin_va_start(list, text);
    count += format_list(line + count, sizeof line - count - 2, text, list);
    __builtin_va_end(list);
    line[count++] = '\r';
    line[count++] = '\n';
    take(&log_lock);
    Entry file;
    u32 done;
    int error = file_find(&volumes[0], "SYSTEM/SERVER.LOG", &file);
    if (error == NOT_FOUND) {
        error = file_create(&volumes[0], "SYSTEM/SERVER.LOG", ARCHIVE, &file);
    }
    if (!error) {
        error = file_write(&volumes[0], &file, file.size, line, count, &done);
    }
    if (!error) {
        error = file_save(&volumes[0], &file, 0);
    }
    release(&log_lock);
    if (error && error != NOT_MOUNTED) {
        print_colour(RED, "The log cannot be written: %s\n", error_text(error));
    }
}
