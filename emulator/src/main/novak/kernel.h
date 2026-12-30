/* Novak NetWork 3.11, a server system for the 386 of TactCraft. */
#ifndef KERNEL_H
#define KERNEL_H

typedef unsigned char u8;
typedef unsigned short u16;
typedef unsigned int u32;
#define NULL ((void *) 0)
#define COUNT(array) (sizeof(array) / sizeof((array)[0]))

static inline void out8(u16 port, u8 value) { __asm__ volatile("outb %0, %1" : : "a"(value), "Nd"(port)); }
static inline void out16(u16 port, u16 value) { __asm__ volatile("outw %0, %1" : : "a"(value), "Nd"(port)); }
static inline u8 in8(u16 port) { u8 v; __asm__ volatile("inb %1, %0" : "=a"(v) : "Nd"(port)); return v; }
static inline u16 in16(u16 port) { u16 v; __asm__ volatile("inw %1, %0" : "=a"(v) : "Nd"(port)); return v; }

/* ---- lib.c ---- */
void *memcpy(void *to, const void *from, u32 count);
void *memset(void *to, int value, u32 count);
int memcmp(const void *a, const void *b, u32 count);
u32 strlen(const char *s);
int same(const char *a, const char *b);                      /* without regard to case */
void copy(char *to, const char *from, u32 size);             /* cuts what does not fit */
char upper(char c);
/* %s %u %x %c, with a width as in %-8s, %3u or %02u */
int format(char *to, u32 size, const char *text, ...);
int format_list(char *to, u32 size, const char *text, __builtin_va_list list);

/* ---- process.c: processes give the processor away only when they wait, as those of NetWare 3 did ---- */
#define TICKS_PER_SECOND 18
extern volatile u32 ticks;
typedef struct { u8 taken; } Lock;
typedef struct Process {
    u32 stack;
    const char *name;
    const void *waits_for;      /* NULL when it only waits for the time */
    u32 until;                  /* 0: for ever */
    u8 used, ready;
} Process;
#define PROCESSES 21
extern Process processes[PROCESSES];
void process_start(const char *name, void (*run)(void *), void *argument);
void yield(void);
int wait_for(const void *event, u32 most_ticks);             /* 0 for no limit; returns whether it happened */
/* For what an interrupt changes: nothing can happen between the look at it and the wait. */
#define WAIT_WHILE(condition, event, most_ticks) do { \
        __asm__ volatile("cli"); \
        while ((condition) && wait_for(event, most_ticks)) { } \
        __asm__ volatile("sti"); \
    } while (0)
void sleep(u32 count);
void wake(const void *event);                                /* also from an interrupt */
void take(Lock *lock);
void release(Lock *lock);
u32 busy_percent(void);                                      /* since the last call */
void listen(int irq, void (*handler)(void));

/* ---- screen.c ---- */
enum { CONSOLE, MONITOR, SCREENS };
enum { WHITE = 7, BRIGHT = 15, GREEN = 10, RED = 12, YELLOW = 14, PANEL = 0x1F };
void screen_start(void);
void show(int screen);
int shown(void);
void wait_until_shown(int screen);
void print(const char *text, ...);                           /* on the console */
void print_colour(u8 colour, const char *text, ...);
void clear_console(void);
void put_text(int screen, int x, int y, int width, u8 colour, const char *text, ...);
void fill(int screen, int x, int y, int width, int height, u8 colour, u8 c);
void read_line(char *to, u32 size, const char *prompt);
void read_password(char *to, u32 size, const char *prompt); /* shows stars */

/* ---- keyboard.c ---- */
void keyboard_start(void);
int read_key(void);                                          /* waits */
void key_typed(char c);                                      /* from an interrupt */

/* ---- disk.c: hard disks behind a cache that fills the memory ---- */
#define SECTOR 512
typedef struct {
    u8 there;
    u32 sectors;
    u32 first, count;           /* of its DOS partition */
} HardDisk;
#define DISKS 2
extern HardDisk disks[DISKS];
extern u32 memory_kib, cache_blocks, cache_used, cache_hits, cache_misses;
void disk_start(void);
/* Not over the end of a block: SECTORS_PER_BLOCK sectors from a multiple of that */
#define SECTORS_PER_BLOCK 8
int disk_read(int disk, u32 sector, u32 offset, void *to, u32 count);
int disk_write(int disk, u32 sector, u32 offset, const void *from, u32 count);
enum { ALONE, COPYING, COMPLETE };
extern u8 mirror;                                            /* unless ALONE, disk 2 gets everything that disk 1 gets */
int disk_copy_block(u32 sector);                             /* to disk 2; returns whether it was different there */
void disk_forget(int disk);                                  /* takes it out of the cache */

/* ---- mirror.c ---- */
void mirror_mount(void);
int mirror_has(int disk);
void mirror_failed(void);
void mirror_command(const char *what);

/* ---- tape.c ---- */
void tape_command(void);
void backup_command(const char *volume);
void restore_command(char *path);

/* ---- line.c: the console on a terminal at a COM port ---- */
void line_command(const char *port);
void line_put(u8 colour, char c);
void line_clear(void);

/* ---- files.c: FAT16 volumes ---- */
enum { OK, NOT_FOUND, NO_PATH, DENIED, FULL, EXISTS, BAD_NAME, DISK_ERROR, NOT_MOUNTED, NO_MORE, NOT_EMPTY, IN_USE };
enum { READ_ONLY = 1, HIDDEN = 2, SYSTEM = 4, LABEL = 8, DIRECTORY = 16, ARCHIVE = 32 };
typedef struct {
    char name[13];
    u8 attributes;
    u16 time, date;
    u16 cluster;
    u16 near_index, near_cluster; /* the last one used, so that long files are not followed from their start */
    u32 size;
    u32 valid;                  /* a file that was made longer holds old data of others from here on: read zeros */
    u32 sector;                 /* where its directory entry is */
    u16 offset;
} Entry;
typedef struct {
    char name[9];
    u8 disk, mounted;
    u16 root;                   /* the directory that clients see as its top, 0 for that of the disk */
    u8 per_cluster, fats;
    u32 fat, fat_size, top, top_sectors, data, clusters, next_free, free;
    Lock lock;
} Volume;
#define VOLUMES 2
extern Volume volumes[VOLUMES];
int volume_mount(int number);
Volume *volume_find(const char *name);
/* Paths are relative to the top of the volume, with / or \ between the names. */
int file_find(Volume *v, const char *path, Entry *found);
int file_create(Volume *v, const char *path, u8 attributes, Entry *made);      /* also directories */
int file_read(Volume *v, Entry *file, u32 at, void *to, u32 count, u32 *done);
int file_write(Volume *v, Entry *file, u32 at, const void *from, u32 count, u32 *done);   /* then file_save */
int file_save(Volume *v, Entry *file, int stamped);                            /* stamped: with the time it has already */
int file_resize(Volume *v, Entry *file, u32 size);
int file_fill(Volume *v, Entry *file);                                         /* writes these zeros */
int file_delete(Volume *v, const char *path);                                  /* also empty directories */
int file_rename(Volume *v, const char *from, const char *to);
int file_attributes(Volume *v, const char *path, u8 attributes);
int file_list(Volume *v, u16 directory, u32 *index, Entry *next);              /* index: 0 to begin with */
int file_replace(Volume *v, const char *path, const void *text, u32 count);    /* a whole small file */
const char *error_text(int error);
void append_log(const char *text, ...);

/* ---- network.c ---- */
typedef struct {
    u8 loaded, wide;
    u16 port;
    u8 irq;
    u8 address[6];
    u32 received, sent, lost;
} NetworkCard;
extern NetworkCard card;
int network_start(u16 port, u8 irq);
int network_send(const u8 *frame, u32 size);
#define LARGEST 1514
typedef struct Packet { struct Packet *next; u32 size; u8 data[LARGEST + 6]; } Packet;
Packet *packet_take(void);                                   /* waits for a frame of ours */
Packet *packet_take_ip(u32 most_ticks);                      /* 0 waits for ever, otherwise NULL when nothing came */
void packet_free(Packet *packet);

/* ---- tcpip.c ---- */
#define MSS 536
#define WINDOW (4 * MSS)
typedef struct { u8 loaded; u8 address[4], mask[4], gateway[4]; u32 connections; } Tcpip;
extern Tcpip tcpip;
typedef struct Connection {
    u8 used, open, taken, ended, reset, closing, closed, tries;
    u8 mac[6], ip[4];
    u16 port, own_port, longest;
    u32 first, next, expected, sent_at;                      /* number of the first byte of `out`, of what is sent next, of theirs */
    u32 out_size, in_size;
    u8 out[WINDOW], in[WINDOW];
} Connection;
int address_read(const char *text, u8 *address);             /* also 5 and 2.5, which are 192.168.1.5 and 192.168.2.5 */
void tcpip_start(void);
int tcp_listen(u16 port);                                    /* 0 when somebody listens there already */
Connection *tcp_accept(u16 port);                            /* waits */
u32 tcp_read(Connection *c, void *to, u32 size, u32 most_ticks); /* 0 at the end, or when nothing came */
int tcp_write(Connection *c, const void *from, u32 count);   /* 0 when the other one is gone */
void tcp_close(Connection *c);

/* ---- web.c ---- */
extern u32 web_requests;
int web_start(u16 port);

/* ---- hosts.c: names and addresses ---- */
extern u8 dns_loaded, dhcp_first, dhcp_last;                 /* dhcp_first: 0 when it does not run */
int dns_start(void);
int dhcp_start(u32 first, u32 last);
u32 dns_answer(const u8 *question, u32 count, u8 *to);       /* 0 for none; `to` has room for LARGEST_ANSWER */
u32 dhcp_answer(const u8 *question, u32 count, u8 *to);
void address_seen(const u8 *ip, const u8 *mac);
#define LARGEST_ANSWER 330
void host_command(const char *what, const char *name, const char *address);
void lease_command(const char *what);

/* ---- users.c ---- */
#define NAME 16
#define USERS 64
#define SUPERVISOR 0
#define EVERYONE 255
enum { NONE, READ = 1, WRITE = 2 };
typedef struct { char name[NAME]; u8 used; u32 secret[2]; } User;
extern User users[USERS];
void users_load(void);
void users_merge(void);
int user_find(const char *name);                             /* -1 when there is none */
const char *user_name(int user);
int user_add(const char *name, const char *password);
void user_remove(int user);
void user_password(int user, const char *password);
void user_secret(int user, const u32 *secret);
int user_answers(int user, const u32 *challenge, const u32 *answer);
void user_decode(int user, u32 *block);
int right_set(int user, int volume, const char *path, int right);
void rights_print(int user);
int right_of(int user, int volume, const char *path);
int right_below(int user, int volume, const char *path);     /* whether the user may see the way to something deeper */

/* ---- mail.c ---- */
int mail_box(int user);                                      /* makes it when there is none */
int mail_post(int from, int to, const char *subject, Volume *v, Entry *text);
u32 mail_new(int user);                                      /* how many letters were not read */
u32 mail_list(int user, u32 before, char *to, u32 size);

/* ---- talk.c ---- */
void talk_say(const char *room, const char *text, ...);
u32 talk_listen(const char *room, u32 *known, char *to, u32 size);

/* ---- print.c ---- */
void print_start(void);
int print_data(int session, const char *owner, const void *data, u32 count);
void print_end(int session);
int print_cancel(u32 number, const char *owner);             /* owner: NULL may cancel all */
int print_describe(int number, char *to, u32 size);

/* ---- service.c ---- */
#define SESSIONS 50
void service_start(void);
void service_stop(void);                                     /* saves and closes everything */
int session_describe(int number, char *to, u32 size);        /* returns 0 when there is no such connection */
int session_clear(int number);
void session_clear_user(int user);
int service_uses(Volume *v, const Entry *file);              /* whether a client has it open */
void service_forget(int volume);                             /* closes its files */
u32 session_count(void);

/* ---- console.c ---- */
extern char server_name[16];
extern u8 down;
extern const char startup_path[];                            /* the only file beside volume SYS that a volume path reaches */
void console_run(void *unused);
void monitor_run(void *unused);

/* ---- clock.c ---- */
typedef struct { u16 year; u8 month, day, hour, minute, second; } Time;
Time now(void);
void restart(void) __attribute__((noreturn));
void stop(void) __attribute__((noreturn));
#endif
