#include "kernel.h"

/*
 * The file service. A request, after the 14 bytes of Ethernet and 'N' 'V', the version and REQUEST:
 *     18 session, word    20 number of the request    21 function, or the DOS error in a reply
 *     22 part    23 unused    24 bytes of data, word    26 data
 * The client asks again when no answer comes. The answer to the last request is kept, so nothing is done twice.
 * A client has one request at a time. Long reads and writes go in parts of 1 KB, answered or acknowledged together.
 */
#define REPLY 4
#define HEADER 26
#define PART 1024
#define SEARCHES 32
#define FILES 200
#define HANDLES 400
#define KEPT 64
#define SERVICES 4
/* A client that was silent for so long does not stand in the way */
#define AWAY (15 * 60 * TICKS_PER_SECOND)

enum { HELLO = 1, LOGIN, LOGOUT, WHO, PASSWORD, USERLIST, RIDDLE,
       OPEN = 16, CLOSE, READ_FILE, WRITE_FILE, RESIZE, SAVE, FIND_FIRST, FIND_NEXT, GET_ATTRIBUTES, SET_ATTRIBUTES,
       MAKE_DIRECTORY, REMOVE_DIRECTORY, DELETE, RENAME, SPACE,
       POST = 32, SAY, LISTEN, LEAVE, PRINT, PRINT_END, QUEUE, CANCEL, LETTERS };
#define NO_LOGIN 0xF0

typedef struct { u32 used; u16 id; u8 attributes; char pattern[11]; char path[80]; } Search;
typedef struct {
    u8 used, logged_in, user, address[6];
    u16 number;
    u8 answered;                               /* the number of the last request that is done */
    u32 kept_size, seen, challenge[2];
    u8 parts, failed;                          /* of a write that comes in parts */
    u16 written, next_search;
    u32 searched;
    char room[NAME];                           /* where this user talks */
    Lock lock;
    u8 kept[KEPT];
    Search searches[SEARCHES];
} Session;
typedef struct { u8 users, dirty, stamped; Volume *volume; Entry entry; } File;
typedef struct { File *file; Session *session; u8 mode; } Handle;

static Session sessions[SESSIONS];
static File files[FILES];
static Handle handles[HANDLES];                /* number 0 is not used */
static u16 last_session;
static Lock opening;
static u8 anything_dirty;

/* ---- Files that are open ---- */

static int flush(File *file) {
    if (!file->dirty) {
        return OK;
    }
    file->dirty = 0;
    return file_save(file->volume, &file->entry, file->stamped);
}

static void close(Handle *h) {
    File *file = h->file;
    if (!file) {
        return;
    }
    h->file = NULL;
    if (file->users == 1 && file->entry.valid < file->entry.size) {
        file_fill(file->volume, &file->entry);
    }
    flush(file);
    file->users--;
}

static void close_all(Session *s) {
    for (Handle *h = handles; h < handles + HANDLES; h++) {
        if (h->file && h->session == s) {
            close(h);
        }
    }
}

static void enter_room(Session *s, const char *room) {
    if (!same(s->room, room)) {
        if (*s->room) {
            talk_say(s->room, "* %s has left", user_name(s->user));
        }
        copy(s->room, room, NAME);
        if (*room) {
            talk_say(room, "* %s is here", user_name(s->user));
        }
    }
}

static void end_session(Session *s) {
    if (s->used) {
        close_all(s);
        print_end(s->number);
        enter_room(s, "");
        if (s->logged_in) {
            append_log("%s logged out", user_name(s->user));
        }
        s->used = s->logged_in = 0;
    }
}

/* Whether a file is open, for those who want to delete it. */
static int is_open(Volume *v, const Entry *e) {
    for (File *f = files; f < files + FILES; f++) {
        if (f->users && f->volume == v && f->entry.sector == e->sector && f->entry.offset == e->offset) {
            return 1;
        }
    }
    return 0;
}

/* Of the sharing modes of DOS. Who writes without one wants the file alone, so that nobody copies half of it. */
static int denies(u8 mode, int writing) {
    int access = mode & 7, share = mode >> 4 & 7;
    return share == 1 || (share == 0 ? access != 0 : share == 2 ? writing : share == 3 ? !writing : 0);
}

static int conflict(const Handle *other, u8 mode) {
    int mine = mode & 7, theirs = other->mode & 7;  /* 0 reads, 1 writes, 2 both */
    return ((mine != 1) && denies(other->mode, 0)) || (mine != 0 && denies(other->mode, 1))
            || ((theirs != 1) && denies(mode, 0)) || (theirs != 0 && denies(mode, 1));
}

/* Files stay open when a program crashes. Every few seconds what they became goes to their directories. */
static void flusher(void *unused) {
    (void) unused;
    for (;;) {
        while (!anything_dirty) {
            wait_for(&anything_dirty, 0);
        }
        sleep(5 * TICKS_PER_SECOND);
        anything_dirty = 0;
        for (File *f = files; f < files + FILES; f++) {
            if (f->users) {
                flush(f);
            }
        }
    }
}

/* ---- Requests ---- */

typedef struct {
    Session *session;
    u8 *data;                                  /* of the request */
    u32 size;
    u8 *frame, *reply;                         /* of the answer: reply is its data */
    u32 count;
    int again;                                 /* rather work again than keep the answer */
} Job;

static u16 word_at(const u8 *p) { return p[0] | p[1] << 8; }
static u32 long_at(const u8 *p) { return word_at(p) | (u32) word_at(p + 2) << 16; }

static void put_word(Job *j, u32 value) {
    j->reply[j->count++] = value;
    j->reply[j->count++] = value >> 8;
}

static void put_long(Job *j, u32 value) {
    put_word(j, value);
    put_word(j, value >> 16);
}

static int dos_error(int error) {
    static const u8 codes[] = {[OK] = 0, [NOT_FOUND] = 2, [NO_PATH] = 3, [DENIED] = 5, [FULL] = 39, [EXISTS] = 80, [BAD_NAME] = 3,
            [DISK_ERROR] = 31, [NOT_MOUNTED] = 3, [NO_MORE] = 18, [NOT_EMPTY] = 5, [IN_USE] = 32};
    return codes[error];
}

static void send(Job *j, int status, int part) {
    u8 *f = j->frame;
    f[21] = status;
    f[22] = part;
    f[24] = j->count;
    f[25] = j->count >> 8;
    network_send(f, HEADER + j->count);
}

/* A path of the client is \VOLUME\DIRECTORY\FILE. Returns what comes after the volume, with one \ between the names. */
typedef struct { Volume *volume; int number; char path[80]; } Place;

static int locate(const u8 *from, u32 size, Place *p) {
    char name[13];
    u32 i = 0, n = 0;
    while (i < size && from[i] == '\\') {
        i++;
    }
    for (; i < size && from[i] && from[i] != '\\' && n < sizeof name - 1; i++) {
        name[n++] = from[i];
    }
    name[n] = 0;
    p->volume = NULL;
    p->path[0] = 0;
    if (n == 0) {
        return OK;                             /* the top, where the volumes are */
    }
    p->volume = volume_find(name);
    if (!p->volume || !p->volume->mounted) {
        return NO_PATH;
    }
    p->number = p->volume - volumes;
    while (i < size && from[i] == '\\') {
        i++;
    }
    for (n = 0; i < size && from[i] && n < sizeof p->path - 1; i++) {
        p->path[n++] = from[i];
    }
    p->path[n] = 0;
    return OK;
}

/* Cuts the last name off. Returns where it is. */
static char *last_name(char *path) {
    char *name = path;
    for (char *c = path; *c; c++) {
        if (*c == '\\') {
            name = c + 1;
        }
    }
    if (name > path) {
        name[-1] = 0;
    }
    return name;
}

static int may(Session *s, Place *p, int right) { return (right_of(s->user, p->number, p->path) & right) == right; }

/* To make, delete or rename something one must be allowed to write to its directory, too. */
static int may_change(Session *s, Place *p) {
    char directory[80];
    copy(directory, p->path, sizeof directory);
    char *name = last_name(directory);
    if (name == directory) {
        *directory = 0;
    }
    return p->volume && *p->path && may(s, p, WRITE) && (right_of(s->user, p->number, directory) & WRITE);
}

static int may_see(Session *s, int volume, const char *path) {
    return (right_of(s->user, volume, path) & READ) || right_below(s->user, volume, path);
}

static int open(Job *j, Session *s) {
    u8 action = j->data[0], mode = j->data[1], attributes = j->data[2];
    int writing = (mode & 7) != 0, taken = 1;
    Place p;
    Entry e;
    int error = locate(j->data + 4, j->size - 4, &p);
    if (error) {
        return error;
    }
    if (!p.volume || !may(s, &p, READ) || (writing && !may(s, &p, WRITE))) {
        return DENIED;
    }
    error = file_find(p.volume, p.path, &e);
    if (error == NOT_FOUND && (action & 0x10)) {
        if (!may_change(s, &p)) {
            return DENIED;
        }
        error = file_create(p.volume, p.path, (attributes & (READ_ONLY | HIDDEN | SYSTEM)) | ARCHIVE, &e);
        taken = 2;
    } else if (!error && !(action & 3)) {
        return EXISTS;
    }
    if (error) {
        return error;
    }
    if (e.attributes & DIRECTORY || (taken != 2 && (e.attributes & READ_ONLY) && (writing || (action & 2)))) {
        return DENIED;
    }
    if (taken == 1 && (action & 2)) {
        if (!may(s, &p, WRITE)) {
            return DENIED;
        }
        taken = 3;
    }
    File *file = NULL, *unused = NULL;
    for (File *f = files; f < files + FILES; f++) {
        if (f->users && f->volume == p.volume && f->entry.sector == e.sector && f->entry.offset == e.offset) {
            file = f;
        } else if (!f->users && !unused) {
            unused = f;
        }
    }
    int number = 0;
    for (int i = HANDLES - 1; i > 0; i--) {
        Handle *h = &handles[i];
        if (h->file && h->file == file && h->session != s && conflict(h, taken == 3 && !writing ? mode | 1 : mode)) {
            if (ticks - h->session->seen < AWAY) {
                return IN_USE;
            }
            end_session(h->session);
        }
        if (!h->file) {
            number = i;
        }
    }
    if (file && !file->users) {                /* only somebody who is away had it: read what was saved then */
        file = NULL;
        error = file_find(p.volume, p.path, &e);
        if (error) {
            return error;
        }
    }
    if (!number || (!file && !unused)) {
        return DENIED;
    }
    if (!file) {
        file = unused;
        *file = (File) {.volume = p.volume, .entry = e};
    }
    file->users++;
    handles[number] = (Handle) {file, s, mode};
    if (taken == 2 && (e.attributes & READ_ONLY)) {
        file->entry.attributes &= ~READ_ONLY;  /* its maker may fill it */
    }
    if (taken == 3) {
        error = file_resize(file->volume, &file->entry, 0);
        if (error) {
            close(&handles[number]);
            return error;
        }
    }
    put_word(j, number);
    j->reply[j->count++] = e.attributes;
    j->reply[j->count++] = taken;
    put_word(j, file->entry.time);
    put_word(j, file->entry.date);
    put_long(j, file->entry.size);
    return OK;
}

static Handle *handle_of(Job *j) {
    u16 number = word_at(j->data);
    Handle *h = number && number < HANDLES ? &handles[number] : NULL;
    return h && h->file && h->session == j->session ? h : NULL;
}

static void changed(File *file) {
    file->dirty = 1;
    file->stamped = 0;
    if (!anything_dirty) {
        anything_dirty = 1;
        wake(&anything_dirty);
    }
}

/* Answers in parts of its own. Each says how much there is in all and where it belongs. */
static int read_file(Job *j) {
    Handle *h = handle_of(j);
    u32 at = long_at(j->data + 2), most = word_at(j->data + 6), done;
    if (!h) {
        return -6;
    }
    if ((h->mode & 7) == 1) {
        return DENIED;
    }
    u32 size = h->file->entry.size, total = at >= size ? 0 : most < size - at ? most : size - at;
    if (total > 16 * PART) {
        total = 16 * PART;
    }
    u32 sent = 0;
    do {
        j->count = 0;
        put_word(j, total);
        put_word(j, sent);
        int error = file_read(h->file->volume, &h->file->entry, at + sent, j->reply + 4, total - sent < PART ? total - sent : PART, &done);
        if (error) {
            j->count = 0;
            return error;
        }
        j->count += done;
        send(j, 0, sent / PART);
        sent += done;
    } while (sent < total && done && h->file);
    return -1;                                 /* it is all said */
}

/* Data: handle, where the whole goes, its length, where this part is in it, and the part. Answer after the last one. */
static int write_file(Job *j) {
    Session *s = j->session;
    Handle *h = handle_of(j);
    u32 at = long_at(j->data + 2), total = word_at(j->data + 6), inside = word_at(j->data + 8), size = j->size - 10, done;
    if (!h) {
        return -6;
    }
    if ((h->mode & 7) == 0) {
        return DENIED;
    }
    u32 bit = 1u << (inside / PART), all = (1u << ((total + PART - 1) / PART)) - 1;
    if (j->size < 10 || total > 8 * PART || inside + size > total) {
        return -13;
    }
    if (!(s->parts & bit)) {
        if (!s->failed) {
            s->failed = file_write(h->file->volume, &h->file->entry, at + inside, j->data + 10, size, &done);
            s->written += done;
            changed(h->file);
        }
        s->parts |= bit;
    }
    if (s->parts != all) {
        return -2;                             /* more to come */
    }
    if (s->failed && s->failed != FULL) {
        return s->failed;
    }
    put_word(j, s->written);
    return OK;
}

/* ---- Directories ---- */

static void to_pattern(const char *name, char *pattern) {
    int at = 0, most = 8;
    memset(pattern, ' ', 11);
    for (; *name; name++) {
        if (*name == '.') {
            at = 8;
            most = 11;
        } else if (*name == '*') {
            while (at < most) {
                pattern[at++] = '?';
            }
        } else if (at < most) {
            pattern[at++] = upper(*name);
        }
    }
}

static int matches(const char *pattern, const char *name) {
    for (int i = 0; i < 11; i++) {
        if (pattern[i] != '?' && pattern[i] != name[i]) {
            return 0;
        }
    }
    return 1;
}

static void put_entry(Job *j, const char *name, const Entry *e, u32 next) {
    memcpy(j->reply + j->count, name, 11);
    j->count += 11;
    j->reply[j->count++] = e->attributes;
    put_word(j, e->time);
    put_word(j, e->date);
    put_long(j, e->attributes & DIRECTORY ? 0 : e->size);
    put_word(j, next);
}

/* Answer: search, how many there are, whether these are the last, then the entries, each with where to go on after it. */
static int find(Job *j, Search *search, u32 index) {
    Session *s = j->session;
    Place p;
    Entry e;
    char name[11];
    int error = locate((const u8 *) search->path, sizeof search->path, &p), end = 0;
    u8 count = 0;
    if (error) {
        return error;
    }
    put_word(j, search->id);
    put_word(j, 0);
    if (!p.volume) {
        memset(&e, 0, sizeof e);
        if ((search->attributes & 0x3F) == LABEL) {
            if (index == 0) {
                to_pattern(server_name, name);
                for (u32 i = 8; i < 11 && strlen(server_name) > 8; i++) {
                    name[i] = i < strlen(server_name) ? server_name[i] : ' ';
                }
                e.attributes = LABEL;
                put_entry(j, name, &e, 1);
                count = 1;
            }
        } else {
            e.attributes = DIRECTORY;
            e.date = (1993 - 1980) << 9 | 1 << 5 | 1;
            for (; index < VOLUMES; index++) {
                to_pattern(volumes[index].name, name);
                if (volumes[index].mounted && (search->attributes & DIRECTORY) && matches(search->pattern, name) && may_see(s, index, "")) {
                    put_entry(j, name, &e, index + 1);
                    count++;
                }
            }
        }
        end = 1;
    } else {
        int readable = may(s, &p, READ);
        u16 directory = p.volume->root;
        if (*p.path) {
            error = file_find(p.volume, p.path, &e);
            if (error || !(e.attributes & DIRECTORY)) {
                return error == DISK_ERROR ? error : NO_PATH;
            }
            directory = e.cluster;
        }
        if (!readable && !right_below(s->user, p.number, p.path)) {
            return DENIED;
        }
        while (j->count + 22 <= PART) {
            error = file_list(p.volume, directory, &index, &e);
            if (error) {
                end = 1;
                break;
            }
            to_pattern(e.name, name);
            if ((e.attributes & (HIDDEN | SYSTEM | DIRECTORY) & ~search->attributes) || !matches(search->pattern, name)) {
                continue;
            }
            if (e.attributes & DIRECTORY) {
                char path[96];
                format(path, sizeof path, *p.path ? "%s\\%s" : "%s%s", p.path, e.name);
                if (!may_see(s, p.number, path)) {
                    continue;
                }
            } else if (!readable) {
                continue;
            }
            put_entry(j, name, &e, index);
            count++;
        }
        if (error && error != NO_MORE) {
            return error;
        }
    }
    j->reply[2] = count;
    j->reply[3] = end;
    return count ? OK : NO_MORE;
}

/* A session remembers the searches that it used last: a program may look into many directories on its way through one.
   A search for one name is over with its first answer, so it pushes out no other. */
static int find_first(Job *j) {
    Session *s = j->session;
    Search one, *search = &one;
    copy(one.path, (char *) j->data + 2, sizeof one.path);
    to_pattern(last_name(one.path), one.pattern);          /* which cuts it off the path */
    for (int i = 0; i < 11; i++) {
        if (one.pattern[i] == '?') {
            search = &s->searches[0];
            for (Search *other = s->searches; other < s->searches + SEARCHES; other++) {
                search = other->used < search->used ? other : search;
            }
            break;
        }
    }
    search->id = s->next_search ? s->next_search : 1;
    s->next_search = search->id + 1;
    search->used = ++s->searched;
    search->attributes = j->data[0];
    memcpy(search->pattern, one.pattern, sizeof one.pattern);
    memcpy(search->path, one.path, sizeof one.path);
    return find(j, search, 0);
}

static int find_next(Job *j) {
    Session *s = j->session;
    u16 id = word_at(j->data);
    for (Search *search = s->searches; search < s->searches + SEARCHES; search++) {
        if (search->used && search->id == id) {
            search->used = ++s->searched;
            return find(j, search, word_at(j->data + 2));
        }
    }
    return NO_MORE;
}

/* ---- Everything else about files ---- */

static int with_path(Job *j, int function) {
    Session *s = j->session;
    Place p, to;
    Entry e;
    u32 skip = function == SET_ATTRIBUTES ? 2 : 0;
    int error = locate(j->data + skip, j->size - skip, &p);
    if (error) {
        return error;
    }
    if (function == SPACE) {
        Volume *v = p.volume ? p.volume : &volumes[0];
        put_word(j, v->per_cluster);
        put_word(j, v->clusters);
        put_word(j, SECTOR);
        put_word(j, v->free);
        return OK;
    }
    if (function == GET_ATTRIBUTES) {
        memset(&e, 0, sizeof e);
        e.attributes = DIRECTORY;
        if (p.volume && !may_see(s, p.number, p.path)) {
            return DENIED;
        }
        if (p.volume && *p.path) {
            error = file_find(p.volume, p.path, &e);
            if (error) {
                return error;
            }
        }
        put_word(j, e.attributes);
        put_word(j, e.time);
        put_word(j, e.date);
        put_long(j, e.size);
        return OK;
    }
    if (!may_change(s, &p)) {
        return DENIED;
    }
    if (function == MAKE_DIRECTORY) {
        error = file_create(p.volume, p.path, DIRECTORY, &e);
        return error == EXISTS ? DENIED : error;
    }
    error = file_find(p.volume, p.path, &e);
    if (error) {
        return error;
    }
    if (function == SET_ATTRIBUTES) {
        return file_attributes(p.volume, p.path, j->data[0]);
    }
    if (is_open(p.volume, &e)) {
        return IN_USE;
    }
    if (function == RENAME) {
        u32 n = strlen((char *) j->data) + 1;
        if (n >= j->size || (error = locate(j->data + n, j->size - n, &to))) {
            return NO_PATH;
        }
        if (to.volume != p.volume) {
            return -17;
        }
        return may_change(s, &to) ? file_rename(p.volume, p.path, to.path) : DENIED;
    }
    if (!(e.attributes & DIRECTORY) != (function == DELETE)) {
        return function == DELETE ? DENIED : NO_PATH;
    }
    return file_delete(p.volume, p.path);
}

/* ---- Coming and going ---- */

static Session *new_session(const u8 *address) {
    Session *best = NULL;
    for (Session *s = sessions; s < sessions + SESSIONS; s++) {
        if (s->used && !memcmp(s->address, address, 6)) {
            best = s;                          /* the client started anew */
            break;
        }
        if (!s->used) {
            best = best && !best->used ? best : s;
        } else if (ticks - s->seen > AWAY && (!best || (best->used && s->seen < best->seen))) {
            best = s;
        }
    }
    if (best) {
        end_session(best);
        memset(best, 0, sizeof *best - sizeof best->searches);
        memcpy(best->address, address, 6);
        best->used = 1;
        best->number = ++last_session ? last_session : ++last_session;
        for (int i = 0; i < SEARCHES; i++) {
            best->searches[i].used = 0;
        }
        out8(0x43, 0);
        Time t = now();
        best->challenge[0] = ticks * 0x9E3779B9 ^ in8(0x40) << 24 ^ in8(0x40) << 8 ^ best->number;
        best->challenge[1] = (t.day * 86400 + t.hour * 3600 + t.minute * 60 + t.second) * 0x41C64E6D + card.received;
    }
    return best;
}

static int login(Job *j) {
    Session *s = j->session;
    char name[NAME];
    u32 answer[2];
    copy(name, (char *) j->data, NAME);
    memcpy(answer, j->data + NAME, 8);
    int user = user_find(name);
    if (user < 0 || user == EVERYONE || !user_answers(user, s->challenge, answer)) {
        if (j->data[NAME + 8]) {               /* else LOGIN only looks whether there is a password */
            append_log("Wrong name or password for %s", name);
            sleep(TICKS_PER_SECOND);           /* so that nobody tries thousands */
        }
        return DENIED;
    }
    if (s->logged_in) {
        close_all(s);
        print_end(s->number);
        enter_room(s, "");
    }
    s->user = user;
    s->logged_in = 1;
    append_log("%s logged in from %02x:%02x:%02x:%02x:%02x:%02x", user_name(user), s->address[0], s->address[1], s->address[2],
            s->address[3], s->address[4], s->address[5]);
    j->count = format((char *) j->reply, KEPT - HEADER, user == SUPERVISOR ? "\\SYS" : "\\SYS\\USERS\\%s", user_name(user)) + 1;
    mail_box(user);
    j->reply[j->count++] = mail_new(user);     /* behind the path of the home */
    return OK;
}

static int work(Job *j, int function) {
    Session *s = j->session;
    Handle *h;
    switch (function) {
        case LOGIN:
            return login(j);
        case LOGOUT:
            close_all(s);
            print_end(s->number);
            enter_room(s, "");
            if (s->logged_in) {
                append_log("%s logged out", user_name(s->user));
            }
            s->logged_in = 0;
            return OK;
        case WHO:
            copy((char *) j->reply, s->logged_in ? user_name(s->user) : "", NAME);
            copy((char *) j->reply + NAME, server_name, NAME);
            j->count = 2 * NAME;
            return OK;
        case RIDDLE:
            memcpy(j->reply, s->challenge, 8);
            j->count = 8;
            return OK;
        default:
            break;
    }
    if (!s->logged_in) {
        return -NO_LOGIN;
    }
    switch (function) {
        case PASSWORD: {                       /* the riddle once more for the old one, and the new secret in its code */
            u32 parts[4];
            memcpy(parts, j->data, sizeof parts);
            if (!user_answers(s->user, s->challenge, parts)) {
                return DENIED;
            }
            user_decode(s->user, parts + 2);
            user_secret(s->user, parts + 2);
            append_log("%s has a new password", user_name(s->user));
            return OK;
        }
        case USERLIST:
            for (int i = 0; i < SESSIONS && j->count + NAME <= PART; i++) {
                if (sessions[i].used && sessions[i].logged_in) {
                    memset(j->reply + j->count, 0, NAME);
                    copy((char *) j->reply + j->count, user_name(sessions[i].user), NAME);
                    j->count += NAME;
                }
            }
            return OK;
        case POST: {                           /* to, 48 bytes for the subject, and a file with the text */
            char to[NAME], subject[49];
            Place p;
            Entry e;
            copy(to, (char *) j->data, NAME);
            copy(subject, (char *) j->data + NAME, sizeof subject);
            int whom = user_find(to);
            if (whom < 0) {
                return NOT_FOUND;
            }
            int error = locate(j->data + NAME + 48, j->size > NAME + 48 ? j->size - NAME - 48 : 0, &p);
            if (!error && (!p.volume || !may(s, &p, READ))) {
                error = DENIED;
            }
            if (!error) {
                error = file_find(p.volume, p.path, &e);
            }
            if (error || e.attributes & DIRECTORY) {
                return error == NOT_FOUND ? NO_PATH : error ? error : DENIED;
            }
            return mail_post(s->user, whom, subject, p.volume, &e);
        }
        case LETTERS:
            j->count = mail_list(s->user, long_at(j->data), (char *) j->reply, PART);
            return OK;
        case SAY:
            if (!*s->room) {
                return DENIED;
            }
            talk_say(s->room, "%s: %s", user_name(s->user), (char *) j->data);
            return OK;
        case LISTEN: {                         /* the last number the client knows, and a room */
            char room[NAME];
            u32 known = long_at(j->data);
            copy(room, (char *) j->data + 4, NAME);
            enter_room(s, room);
            u32 count = talk_listen(room, &known, (char *) j->reply + 4, PART - 4);
            put_long(j, known);
            j->count = 4 + count;
            return OK;
        }
        case LEAVE:
            enter_room(s, "");
            return OK;
        case PRINT:
            return print_data(s->number, user_name(s->user), j->data, j->size);
        case PRINT_END:
            print_end(s->number);
            return OK;
        case QUEUE:                            /* lines of text with a zero behind each */
            for (int i = -1; i < 32 && j->count + 80 <= PART; i++) {
                int count = print_describe(i, (char *) j->reply + j->count, 80);
                j->count += count ? count + 1 : 0;
            }
            return OK;
        case CANCEL:
            return print_cancel(word_at(j->data), s->user == SUPERVISOR ? NULL : user_name(s->user));
        case OPEN: {
            take(&opening);
            int error = open(j, s);
            release(&opening);
            return error;
        }
        case READ_FILE:
            return read_file(j);
        case WRITE_FILE:
            return write_file(j);
        case CLOSE:
        case SAVE:
        case RESIZE: {
            h = handle_of(j);
            if (!h) {
                return -6;
            }
            if (function == RESIZE) {
                if ((h->mode & 7) == 0) {
                    return DENIED;
                }
                int resized = file_resize(h->file->volume, &h->file->entry, long_at(j->data + 2));
                changed(h->file);
                return resized;
            }
            if (function == CLOSE && j->data[2] && (h->mode & 7) != 0) {
                h->file->entry.time = word_at(j->data + 4);
                h->file->entry.date = word_at(j->data + 6);
                h->file->stamped = h->file->dirty = 1;
            }
            int error = flush(h->file);
            if (function == CLOSE) {
                close(h);
            }
            return error;
        }
        case FIND_FIRST:
            return find_first(j);
        case FIND_NEXT:
            return find_next(j);
        case DELETE:
        case RENAME: {
            take(&opening);
            int error = with_path(j, function);
            release(&opening);
            return error;
        }
        case GET_ATTRIBUTES:
        case SET_ATTRIBUTES:
        case MAKE_DIRECTORY:
        case REMOVE_DIRECTORY:
        case SPACE:
            return with_path(j, function);
        default:
            return -1 - 256;
    }
}

static void serve(Packet *packet, u8 *frame) {
    u8 *in = packet->data, function = in[21];
    Job j = {.data = in + HEADER, .size = word_at(in + 24), .frame = frame, .reply = frame + HEADER};
    if (packet->size < HEADER || HEADER + j.size > packet->size) {
        return;
    }
    memset(in + HEADER + j.size, 0, sizeof packet->data - HEADER - j.size);  /* so every text ends */
    memcpy(frame, in + 6, 6);
    memcpy(frame + 6, card.address, 6);
    memcpy(frame + 12, in + 12, HEADER - 12);
    frame[17] = REPLY;
    Session *s = NULL;
    if (function == HELLO) {
        s = new_session(in + 6);
        if (s) {
            frame[18] = s->number;
            frame[19] = s->number >> 8;
            s->answered = in[20];
            memcpy(j.reply, server_name, NAME);
            memcpy(j.reply + NAME, s->challenge, 8);
            j.count = NAME + 8;
        }
        send(&j, s ? 0 : 5, 0);
        return;
    }
    for (Session *each = sessions; each < sessions + SESSIONS; each++) {
        if (each->used && each->number == word_at(in + 18) && !memcmp(each->address, in + 6, 6)) {
            s = each;
        }
    }
    if (!s) {
        send(&j, NO_LOGIN, 0);
        return;
    }
    take(&s->lock);
    s->seen = ticks;
    int ahead = (signed char) (in[20] - s->answered);
    if (ahead < 0 || (ahead == 0 && s->kept_size)) {
        if (ahead == 0) {
            network_send(s->kept, s->kept_size);
        }
        release(&s->lock);
        return;
    }
    if (ahead > 0 && function == WRITE_FILE) {
        static u8 begun[SESSIONS];
        if (begun[s - sessions] != in[20] || !s->parts) {
            begun[s - sessions] = in[20];
            s->parts = s->failed = 0;
            s->written = 0;
        }
    }
    j.session = s;
    int result = work(&j, function);
    if (result == -2) {                        /* a part of a write */
        release(&s->lock);
        return;
    }
    s->parts = 0;
    s->answered = in[20];
    s->kept_size = 0;
    if (result != -1) {
        if (result) {
            j.count = 0;
        }
        send(&j, result >= 0 ? dos_error(result) : result < -256 ? 1 : -result, 0);
        if (function != FIND_FIRST && function != FIND_NEXT && function != USERLIST && function != LISTEN && function != QUEUE && function != LETTERS) {
            s->kept_size = HEADER + j.count;
            memcpy(s->kept, frame, s->kept_size);
        }
    }
    release(&s->lock);
}

static void service(void *frame) {
    for (;;) {
        Packet *packet = packet_take();
        if (!down) {
            serve(packet, frame);
        }
        packet_free(packet);
    }
}

void service_start(void) {
    static u8 frames[SERVICES][LARGEST + 2];
    for (int i = 0; i < SERVICES; i++) {
        process_start("Service", service, frames[i]);
    }
    process_start("Files", flusher, NULL);
}

void service_stop(void) {
    for (int i = 0; i < SESSIONS; i++) {
        session_clear(i);
    }
}

int session_describe(int number, char *to, u32 size) {
    Session *s = &sessions[number];
    if (!s->used) {
        return 0;
    }
    u32 open = 0, idle = (ticks - s->seen) / TICKS_PER_SECOND;
    for (Handle *h = handles; h < handles + HANDLES; h++) {
        open += h->file && h->session == s;
    }
    format(to, size, "%2u  %-10s  %02x:%02x:%02x:%02x:%02x:%02x  %3u files  %3u:%02u idle", number + 1, s->logged_in ? user_name(s->user) : "-",
            s->address[0], s->address[1], s->address[2], s->address[3], s->address[4], s->address[5], open, idle / 60, idle % 60);
    return 1;
}

int session_clear(int number) {
    if (number < 0 || number >= SESSIONS || !sessions[number].used) {
        return 0;
    }
    take(&sessions[number].lock);
    end_session(&sessions[number]);
    release(&sessions[number].lock);
    return 1;
}

int service_uses(Volume *v, const Entry *file) { return is_open(v, file); }

void service_forget(int volume) {
    for (Handle *h = handles; h < handles + HANDLES; h++) {
        Session *s = h->session;
        if (h->file && h->file->volume == &volumes[volume]) {
            take(&s->lock);
            if (h->file && h->session == s && h->file->volume == &volumes[volume]) {
                close(h);
            }
            release(&s->lock);
        }
    }
}

void session_clear_user(int user) {
    for (int i = 0; i < SESSIONS; i++) {
        if (sessions[i].logged_in && sessions[i].user == user) {
            session_clear(i);
        }
    }
}

u32 session_count(void) {
    u32 count = 0;
    for (Session *s = sessions; s < sessions + SESSIONS; s++) {
        count += s->used && s->logged_in;
    }
    return count;
}
