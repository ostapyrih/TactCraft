#include "kernel.h"

/*
 * Who may do what. Everything is in SYSTEM/USERS.TXT, for example
 *     USER IVAN 0123ABCD 4567CDEF
 *     RIGHT IVAN RW SYS:USERS\IVAN
 * Not the password is there but its secret, and only answers to a riddle go over the network, never the secret.
 */
#define RIGHTS 128
#define PATH 48
#define USERS_FILE "SYSTEM/USERS.TXT"

typedef struct { u8 used, user, volume, right; char path[PATH]; } Right;

User users[USERS];
static Right rights[RIGHTS];
static Lock saving;

/* ---- Secrets, with the cipher TEA of 1994 ---- */

static void encode(const u32 *key, u32 *v) {
    u32 sum = 0;
    for (int i = 0; i < 32; i++) {
        sum += 0x9E3779B9;
        v[0] += ((v[1] << 4) + key[0]) ^ (v[1] + sum) ^ ((v[1] >> 5) + key[1]);
        v[1] += ((v[0] << 4) + key[2]) ^ (v[0] + sum) ^ ((v[0] >> 5) + key[3]);
    }
}

static void decode(const u32 *key, u32 *v) {
    u32 sum = 0x9E3779B9u * 32;
    for (int i = 0; i < 32; i++) {
        v[1] -= ((v[0] << 4) + key[2]) ^ (v[0] + sum) ^ ((v[0] >> 5) + key[3]);
        v[0] -= ((v[1] << 4) + key[0]) ^ (v[1] + sum) ^ ((v[1] >> 5) + key[1]);
        sum -= 0x9E3779B9;
    }
}

static void mix(u32 *secret, const char *text) {
    char block[NAME];
    u32 key[4], v[2] = {secret[0], secret[1]};
    memset(block, 0, NAME);
    for (int i = 0; i < NAME - 1 && text[i]; i++) {
        block[i] = upper(text[i]);
    }
    memcpy(key, block, NAME);
    encode(key, v);
    secret[0] ^= v[0];
    secret[1] ^= v[1];
}

static void make_secret(u32 *secret, const char *name, const char *password) {
    secret[0] = secret[1] = 0;
    mix(secret, password);
    mix(secret, name);
}

int user_answers(int user, const u32 *challenge, const u32 *answer) {
    u32 v[2] = {challenge[0], challenge[1]};
    const u32 *s = users[user].secret, key[4] = {s[0], s[1], s[0], s[1]};
    encode(key, v);
    return v[0] == answer[0] && v[1] == answer[1];
}

void user_decode(int user, u32 *block) {
    const u32 *s = users[user].secret, key[4] = {s[0], s[1], s[0], s[1]};
    decode(key, block);
}

/* ---- The file ---- */

static void save(void) {
    static char text[USERS * 48 + RIGHTS * 96];
    u32 count = 0;
    take(&saving);
    for (int i = 0; i < USERS; i++) {
        if (users[i].used) {
            count += format(text + count, sizeof text - count, "USER %s %08x %08x\r\n", users[i].name, users[i].secret[0], users[i].secret[1]);
        }
    }
    for (Right *r = rights; r < rights + RIGHTS; r++) {
        if (r->used) {
            count += format(text + count, sizeof text - count, "RIGHT %s %s %s:%s\r\n", user_name(r->user),
                    r->right == READ ? "R" : r->right ? "RW" : "NONE", volumes[r->volume].name, r->path);
        }
    }
    int error = file_replace(&volumes[0], USERS_FILE, text, count);
    release(&saving);
    if (error) {
        print_colour(RED, "The users cannot be saved: %s\n", error_text(error));
    }
}

int user_find(const char *name) {
    for (int i = 0; i < USERS; i++) {
        if (users[i].used && same(users[i].name, name)) {
            return i;
        }
    }
    return same(name, "EVERYONE") ? EVERYONE : -1;
}

const char *user_name(int user) { return user == EVERYONE ? "EVERYONE" : users[user].name; }

static User *add(const char *name) {
    for (int i = 0; i < USERS; i++) {
        if (!users[i].used) {
            User *user = &users[i];
            copy(user->name, name, NAME);
            for (char *c = user->name; *c; c++) {
                *c = upper(*c);
            }
            user->used = 1;
            return user;
        }
    }
    return NULL;
}

static int set(int user, int volume, const char *path, int right) {
    char clean[PATH];
    u32 n = 0;
    while (*path == '\\' || *path == '/') {
        path++;
    }
    for (; *path && n < PATH - 1; path++) {
        char c = *path == '/' ? '\\' : upper(*path);
        if (c != '\\' || clean[n - 1] != '\\') {
            clean[n++] = c;
        }
    }
    if (*path) {
        return 0;
    }
    while (n > 0 && clean[n - 1] == '\\') {
        n--;
    }
    clean[n] = 0;
    Right *free = NULL;
    for (Right *r = rights; r < rights + RIGHTS; r++) {
        if (r->used && r->user == user && r->volume == volume && same(r->path, clean)) {
            free = r;
            break;
        }
        if (!r->used && !free) {
            free = r;
        }
    }
    if (free) {
        *free = (Right) {.used = 1, .user = user, .volume = volume, .right = right};
        copy(free->path, clean, PATH);
    }
    return free != NULL;
}

static u32 number(const char *text) {
    u32 value = 0;
    for (; *text; text++) {
        char c = upper(*text);
        value = value * 16 + (c >= 'A' ? c - 'A' + 10 : c - '0');
    }
    return value;
}

static void read_entry(char *line) {
    char *part[4] = {"", "", "", ""};
    for (int i = 0; i < 4 && *line; i++) {
        while (*line == ' ') {
            line++;
        }
        part[i] = line;
        while (*line && *line != ' ') {
            line++;
        }
        if (*line) {
            *line++ = 0;
        }
    }
    if (same(part[0], "USER") && *part[1]) {                /* somebody may be there already when it comes from a cassette */
        int known = user_find(part[1]);
        User *user = known < 0 ? add(part[1]) : known == EVERYONE ? NULL : &users[known];
        if (user) {
            user->secret[0] = number(part[2]);
            user->secret[1] = number(part[3]);
        }
    } else if (same(part[0], "RIGHT")) {
        int user = user_find(part[1]);
        char *path = part[3];
        while (*path && *path != ':') {
            path++;
        }
        if (*path) {
            *path++ = 0;
        }
        Volume *v = volume_find(part[3]);
        if (user >= 0 && v) {
            set(user, v - volumes, path, same(part[2], "RW") ? READ | WRITE : same(part[2], "R") ? READ : NONE);
        }
    }
}

/* With volume SYS. The first start makes the supervisor and a guest who may only read. */
void users_load(void) {
    static char part[512], line[96];
    Entry file;
    u32 at = 0, done = 0, n = 0;
    int error = file_find(&volumes[0], USERS_FILE, &file);
    if (error == NOT_FOUND) {
        char password[NAME];
        add("SUPERVISOR");
        read_password(password, sizeof password, "Password for the user SUPERVISOR: ");
        make_secret(users[SUPERVISOR].secret, "SUPERVISOR", password);
        set(EVERYONE, 0, "PUBLIC", READ);
        user_add("GUEST", "");
        return;
    }
    while (!error && !(error = file_read(&volumes[0], &file, at, part, sizeof part, &done)) && done) {
        for (u32 i = 0; i < done; i++) {
            if (part[i] == '\r' || part[i] == '\n') {
                line[n] = 0;
                read_entry(line);
                n = 0;
            } else if (n < sizeof line - 1) {
                line[n++] = part[i];
            }
        }
        at += done;
    }
    if (error) {
        print_colour(RED, "The users cannot be read: %s\n", error_text(error));
    }
}

/* After USERS.TXT came from a cassette: who was here before stays */
void users_merge(void) {
    users_load();
    save();
}

/* ---- Changes ---- */

int user_add(const char *name, const char *password) {
    for (const char *c = name; *c; c++) {
        if (!(upper(*c) >= 'A' && upper(*c) <= 'Z') && !(*c >= '0' && *c <= '9') && *c != '_' && *c != '-') {
            return BAD_NAME;
        }
    }
    if (!*name || strlen(name) > 8 || same(name, "SUPERVIS")) {
        return BAD_NAME;                /* the directories have the same name, that of SUPERVISOR is cut */
    }
    if (user_find(name) >= 0) {
        return EXISTS;
    }
    User *user = add(name);
    if (!user) {
        return FULL;
    }
    make_secret(user->secret, name, password);
    char home[32];
    Entry e;
    format(home, sizeof home, "USERS\\%s", user->name);
    int error = file_create(&volumes[0], home, DIRECTORY, &e);
    set(user - users, 0, home, READ | WRITE);
    save();
    return error == EXISTS ? OK : error;
}

void user_remove(int user) {
    session_clear_user(user);
    users[user].used = 0;
    for (Right *r = rights; r < rights + RIGHTS; r++) {
        if (r->user == user) {
            r->used = 0;
        }
    }
    save();
}

void user_password(int user, const char *password) {
    make_secret(users[user].secret, users[user].name, password);
    save();
}

void user_secret(int user, const u32 *secret) {
    memcpy(users[user].secret, secret, 8);
    save();
}

int right_set(int user, int volume, const char *path, int right) {
    int done = set(user, volume, path, right);
    if (done) {
        save();
    }
    return done;
}

void rights_print(int user) {
    for (Right *r = rights; r < rights + RIGHTS; r++) {
        if (r->used && r->user == user) {
            print("  %-10s  %-10s  %s:%s\n", user_name(user), r->right == READ ? "read" : r->right ? "read write" : "none", volumes[r->volume].name, r->path);
        }
    }
}

/* ---- What somebody may do ---- */

/* How much of the path `inner` the path `outer` covers, or -1 when inner is not in there. */
static int covers(const char *outer, const char *inner) {
    int n = 0;
    for (; outer[n]; n++) {
        if (upper(inner[n]) != outer[n]) {
            return -1;
        }
    }
    return n == 0 || inner[n] == 0 || inner[n] == '\\' ? n : -1;
}

/* The right to the closest directory counts, and there that of the user before that of everyone. */
int right_of(int user, int volume, const char *path) {
    if (user == SUPERVISOR) {
        return READ | WRITE;
    }
    int best = -1, right = NONE;
    for (Right *r = rights; r < rights + RIGHTS; r++) {
        if (r->used && r->volume == volume && (r->user == user || r->user == EVERYONE)) {
            int n = covers(r->path, path);
            if (n >= 0 && n * 2 + (r->user == user) > best) {
                best = n * 2 + (r->user == user);
                right = r->right;
            }
        }
    }
    return right;
}

int right_below(int user, int volume, const char *path) {
    char outer[PATH];
    copy(outer, path, PATH);
    for (char *c = outer; *c; c++) {
        *c = upper(*c);
    }
    for (Right *r = rights; r < rights + RIGHTS; r++) {
        if (r->used && r->right && r->volume == volume && (r->user == user || r->user == EVERYONE) && covers(outer, r->path) >= 0) {
            return 1;
        }
    }
    return user == SUPERVISOR;
}
