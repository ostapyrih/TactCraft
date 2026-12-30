#include "kernel.h"

#define STARTUP "NOVAK/AUTOEXEC.NCF"

char server_name[16] = "";
static u32 started;
u8 down;

typedef struct { const char *name, *help; void (*run)(char *rest); } Command;
static void execute(char *line);

/* Cuts the first word off. */
static char *word(char **rest) {
    char *start = *rest;
    while (*start == ' ') {
        start++;
    }
    char *end = start;
    while (*end && *end != ' ') {
        end++;
    }
    *rest = *end ? end + 1 : end;
    *end = 0;
    return start;
}

static u32 hex(const char *text) {
    u32 value = 0;
    for (; *text; text++) {
        char c = upper(*text);
        value = value * 16 + (c >= 'A' ? c - 'A' + 10 : c - '0');
    }
    return value;
}

/* ---- Commands ---- */

static int make(const char *path) {
    Entry e;
    int error = file_create(&volumes[0], path, DIRECTORY, &e);
    return error == EXISTS ? OK : error;
}

/* Volume SYS is a directory of disk C:, where DOS finds the files when the server does not run. */
static int mount_sys(void) {
    static const char *const directories[] = {"NOVAK", "NOVAK/SYS", "NOVAK/SYS/SYSTEM", "NOVAK/SYS/PUBLIC", "NOVAK/SYS/USERS"};
    Volume *v = &volumes[0];
    int error = v->mounted ? OK : volume_mount(0);
    for (u32 i = 0; !error && i < COUNT(directories); i++) {
        error = make(directories[i]);
    }
    Entry e;
    if (!error) {
        error = file_find(v, "NOVAK/SYS", &e);
    }
    if (!error) {
        v->root = e.cluster;
    }
    return error;
}

static void mount(char *rest) {
    char *which = word(&rest);
    for (int i = 0; i < VOLUMES; i++) {
        Volume *v = &volumes[i];
        if (!same(which, "ALL") && !same(which, v->name)) {
            continue;
        }
        if (v->mounted && (i > 0 || v->root)) {
            print("%s is mounted already\n", v->name);
            continue;
        }
        if (i > 0 && !disks[v->disk].there) {
            if (!same(which, "ALL")) {
                print("There is no disk for %s\n", v->name);
            }
            continue;
        }
        print("Mounting volume %s\n", v->name);
        int error = i == 0 ? mount_sys() : volume_mount(i);
        if (error) {
            print_colour(RED, "  %s cannot be mounted: %s\n", v->name, error == NOT_FOUND ? "no FAT16 partition, use FDISK and FORMAT in DOS" : error_text(error));
        } else {
            append_log("Volume %s mounted", v->name);
        }
    }
}

static void list_volumes(char *rest) {
    (void) rest;
    print("  Volume      Size, KB    Free, KB\n");
    for (int i = 0; i < VOLUMES; i++) {
        Volume *v = &volumes[i];
        if (v->mounted) {
            print("  %-8s  %10u  %10u\n", v->name, v->clusters * v->per_cluster / 2, v->free * v->per_cluster / 2);
        }
    }
}

static void set_name(char *rest) {
    char *name = word(&rest);
    if (*name) {
        copy(server_name, name, sizeof server_name);
        for (char *c = server_name; *c; c++) {
            *c = upper(*c);
        }
    }
    print("This server is %s\n", server_name);
}

static void load(char *rest) {
    char *module = word(&rest);
    if (same(module, "MONITOR")) {
        show(MONITOR);
    } else if (same(module, "NE2000") || same(module, "NE1000") || same(module, "WAVELAN")) {
        u32 port = 0x300, irq = 5;
        for (char *option = word(&rest); *option; option = word(&rest)) {
            for (char *c = option; *c; c++) {
                if (*c == '=') {
                    *c = 0;
                    if (same(option, "PORT")) {
                        port = hex(c + 1);
                    } else if (same(option, "INT")) {
                        irq = hex(c + 1);
                    }
                    break;
                }
            }
        }
        if (card.loaded) {
            print("The network card is loaded already\n");
        } else if ((port != 0x300 && port != 0x340) || irq > 15 || irq < 2) {
            print("Use port=300 int=5 for the first card, port=340 int=9 for the second\n");
        } else if (network_start(port, irq == 2 ? 9 : irq)) {
            print("Network card at port %x, interrupt %u, address %02x:%02x:%02x:%02x:%02x:%02x\n", port, card.irq, card.address[0],
                    card.address[1], card.address[2], card.address[3], card.address[4], card.address[5]);
            append_log("Network card at port %x started", port);
        } else {
            print_colour(RED, "There is no network card at port %x\n", port);
        }
    } else {
        print("Modules: NE2000, NE1000, WAVELAN, MONITOR\n");
    }
}

static void config(char *rest) {
    (void) rest;
    print("File server %s, Novak NetWork 3.11\n", server_name);
    if (card.loaded) {
        print("  %s at port %x, interrupt %u\n", card.wide ? "NE2000" : "NE1000", card.port, card.irq);
        print("  Frames: %u received, %u sent, %u lost\n", card.received, card.sent, card.lost);
    } else {
        print("  No network card. Type LOAD NE2000\n");
    }
}

static void memory(char *rest) {
    (void) rest;
    print("Memory: %u KB, of these %u KB for the disk cache\n", memory_kib, cache_blocks * 4);
}

static void tell_time(char *rest) {
    (void) rest;
    Time t = now();
    print("%u-%02u-%02u %02u:%02u:%02u\n", t.year, t.month, t.day, t.hour, t.minute, t.second);
}

static void clear(char *rest) {
    (void) rest;
    clear_console();
}

static void go_down(char *rest) {
    (void) rest;
    if (!down) {
        append_log("Server %s went down", server_name);
        for (int i = 0; i < VOLUMES; i++) {
            take(&volumes[i].lock);         /* who writes may finish */
            volumes[i].mounted = 0;
            release(&volumes[i].lock);
        }
        down = 1;
    }
    print_colour(YELLOW, "The server is down. Switch the computer off, or type EXIT for DOS.\n");
}

static void leave(char *rest) {
    (void) rest;
    if (!down) {
        print("Type DOWN first\n");
        return;
    }
    restart();
}

static void help(char *rest);

static const Command commands[] = {
    {"HELP", "this list", help},
    {"CLS", "clear the screen", clear},
    {"CONFIG", "name and network card", config},
    {"DOWN", "stop the server", go_down},
    {"EXIT", "restart with DOS, after DOWN", leave},
    {"LOAD", "start a module: NE2000, NE1000, WAVELAN, MONITOR", load},
    {"MEMORY", "how much there is", memory},
    {"MOUNT", "open a volume: SYS, VOL1 or ALL", mount},
    {"NAME", "show the name of the server, or change it until the next start", set_name},
    {"TIME", "date and time", tell_time},
    {"VOLUMES", "size and free space", list_volumes},
};

static void help(char *rest) {
    (void) rest;
    for (u32 i = 0; i < COUNT(commands); i++) {
        print("  %-9s %s\n", commands[i].name, commands[i].help);
    }
    print("Alt+Esc shows the other screen. What is in C:\\NOVAK\\AUTOEXEC.NCF runs at each start.\n");
}

static void execute(char *line) {
    char *name = word(&line);
    if (!*name || *name == ';' || *name == '#') {
        return;
    }
    for (u32 i = 0; i < COUNT(commands); i++) {
        if (same(name, commands[i].name)) {
            if (down && commands[i].run != leave && commands[i].run != go_down) {
                print("The server is down\n");
            } else {
                commands[i].run(line);
            }
            return;
        }
    }
    print("%s is not a command. Type HELP\n", name);
}

/* ---- The start ---- */

static int read_startup(char *to, u32 size) {
    Entry file;
    u32 done = 0;
    int error = file_find(&volumes[0], STARTUP, &file);
    if (!error) {
        error = file_read(&volumes[0], &file, 0, to, size - 1, &done);
    }
    to[done] = 0;
    return error;
}

/* The first start asks for a name and remembers it. */
static int write_startup(char *to, u32 size) {
    char name[16];
    do {
        read_line(name, sizeof name, "File server name: ");
        for (char *c = name; *c; c++) {
            *c = *c == ' ' ? '_' : upper(*c);
        }
    } while (!*name);
    int count = format(to, size, "name %s\r\nmount all\r\nload ne2000 port=300 int=5\r\n", name);
    Entry file;
    u32 done;
    int error = make("NOVAK");
    if (!error) {
        error = file_create(&volumes[0], STARTUP, ARCHIVE, &file);
    }
    return error ? error : file_write(&volumes[0], &file, 0, to, count, &done);
}

void console_run(void *unused) {
    static char startup[1024], line[78];
    (void) unused;
    print_colour(YELLOW, "Novak NetWork 3.11");
    print("   (C) 1993 Novak\n%u KB of memory, %u KB for the disk cache\n\n", memory_kib, cache_blocks * 4);
    int error = volume_mount(0);
    if (!error) {
        error = read_startup(startup, sizeof startup);
        if (error == NOT_FOUND || error == NO_PATH) {
            error = write_startup(startup, sizeof startup);
        }
    }
    if (error) {
        print_colour(RED, "Disk C: cannot be used: %s\n", error == NOT_FOUND ? "there is no FAT16 partition" : error_text(error));
    }
    for (char *at = startup; *at; ) {
        char *next = at;
        while (*next && *next != '\r' && *next != '\n') {
            next++;
        }
        char *end = next;
        while (*next == '\r' || *next == '\n') {
            next++;
        }
        *end = 0;
        execute(at);
        at = next;
    }
    if (!*server_name) {
        copy(server_name, "SERVER", sizeof server_name);
    }
    started = ticks;
    append_log("Server %s started", server_name);
    print("\n");
    for (;;) {
        char prompt[20];
        format(prompt, sizeof prompt, "%s:", server_name);
        read_line(line, sizeof line, prompt);
        execute(line);
    }
}

/* ---- The other screen ---- */

void monitor_run(void *unused) {
    (void) unused;
    fill(MONITOR, 0, 0, 80, 25, PANEL, ' ');
    for (;;) {
        wait_until_shown(MONITOR);
        u32 up = (ticks - started) / TICKS_PER_SECOND, all = cache_hits + cache_misses, y = 9;
        put_text(MONITOR, 0, 0, 80, 0x70, " Novak NetWork 3.11    %s", server_name);
        put_text(MONITOR, 3, 2, 60, PANEL, "Up for           %u:%02u:%02u", up / 3600, up / 60 % 60, up % 60);
        put_text(MONITOR, 3, 3, 60, PANEL, "Processor busy   %u %%", busy_percent());
        put_text(MONITOR, 3, 4, 60, PANEL, "Disk cache       %u of %u KB used", cache_used * 4, cache_blocks * 4);
        put_text(MONITOR, 3, 5, 60, PANEL, "Found in cache   %u %%", all ? cache_hits / (all / 100 + 1) : 0);
        put_text(MONITOR, 3, 6, 60, PANEL, "Network          %u received, %u sent, %u lost", card.received, card.sent, card.lost);
        put_text(MONITOR, 3, 8, 60, 0x1E, "Volume      Size, KB    Free, KB");
        for (int i = 0; i < VOLUMES; i++) {
            Volume *v = &volumes[i];
            if (v->mounted) {
                put_text(MONITOR, 3, y++, 60, PANEL, "%-8s  %10u  %10u", v->name, v->clusters * v->per_cluster / 2, v->free * v->per_cluster / 2);
            }
        }
        put_text(MONITOR, 0, 24, 80, 0x70, " Esc  back to the console");
        sleep(TICKS_PER_SECOND);
    }
}
