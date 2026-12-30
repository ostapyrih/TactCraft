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
#define PROCESSES 16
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

/* ---- keyboard.c ---- */
void keyboard_start(void);
int read_key(void);                                          /* waits */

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
int disk_read(int disk, u32 sector, u32 offset, void *to, u32 count);          /* within one sector */
int disk_write(int disk, u32 sector, u32 offset, const void *from, u32 count);

/* ---- files.c: FAT16 volumes ---- */
enum { OK, NOT_FOUND, NO_PATH, DENIED, FULL, EXISTS, BAD_NAME, DISK_ERROR, NOT_MOUNTED };
enum { READ_ONLY = 1, HIDDEN = 2, SYSTEM = 4, LABEL = 8, DIRECTORY = 16, ARCHIVE = 32 };
typedef struct {
    char name[13];
    u8 attributes;
    u16 time, date;
    u16 cluster;
    u16 near_index, near_cluster; /* the last one used, so that long files are not followed from their start */
    u32 size;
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
int file_write(Volume *v, Entry *file, u32 at, const void *from, u32 count, u32 *done);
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

/* ---- console.c ---- */
extern char server_name[16];
extern u8 down;
void console_run(void *unused);
void monitor_run(void *unused);

/* ---- clock.c ---- */
typedef struct { u16 year; u8 month, day, hour, minute, second; } Time;
Time now(void);
void restart(void) __attribute__((noreturn));
void stop(void) __attribute__((noreturn));
#endif
