#include "kernel.h"

const char startup_path[] = "NOVAK/AUTOEXEC.NCF";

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

static u32 decimal(const char *text) {
    u32 value = 0;
    for (; *text >= '0' && *text <= '9'; text++) {
        value = value * 10 + *text - '0';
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
    static const char *const directories[] = {"NOVAK", "NOVAK/SYS", "NOVAK/SYS/SYSTEM", "NOVAK/SYS/PUBLIC", "NOVAK/SYS/USERS",
            "NOVAK/SYS/MAIL", "NOVAK/SYS/SYSTEM/QUEUE", "NOVAK/SYS/WEB"};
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
        mirror_mount();
        users_load();
        print_start();
        service_start();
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
        if (i > 0 && mirror_has(v->disk)) {
            if (!same(which, "ALL")) {
                print("Disk 2 is the mirror of disk 1, so there is no %s\n", v->name);
            }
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

/* The value of NAME=value among the options, or NULL */
static char *option(char *rest, const char *name) {
    static char copied[78];
    copy(copied, rest, sizeof copied);
    rest = copied;
    for (char *next = word(&rest); *next; next = word(&rest)) {
        for (char *c = next; *c; c++) {
            if (*c == '=') {
                *c = 0;
                if (same(next, name)) {
                    return c + 1;
                }
                break;
            }
        }
    }
    return NULL;
}

static void print_address(const char *name, const u8 *a) { print("  %s %u.%u.%u.%u\n", name, a[0], a[1], a[2], a[3]); }

static void load_tcpip(char *rest) {
    static const struct { const char *name; u8 *to; } fields[] = {{"ADDR", tcpip.address}, {"MASK", tcpip.mask}, {"GATE", tcpip.gateway}};
    if (tcpip.loaded) {
        print("TCPIP is loaded already\n");
        return;
    }
    if (!card.loaded) {
        print("Load the network card first\n");
        return;
    }
    for (u32 i = 0; i < COUNT(fields); i++) {
        char *value = option(rest, fields[i].name);
        if (value ? !address_read(value, fields[i].to) : i == 0) {
            print("Give this server an address that nobody else has, for example:\n  LOAD TCPIP ADDR=192.168.1.10\n");
            return;
        }
    }
    tcpip_start();
    print_address("TCP/IP started. The address is", tcpip.address);
    append_log("TCP/IP started");
}

static int needs_tcpip(void) {
    if (!tcpip.loaded) {
        print("Load TCP/IP first, for example: LOAD TCPIP ADDR=192.168.1.10\n");
    } else if (!volumes[0].mounted) {
        print("Mount volume SYS first\n");
    }
    return !tcpip.loaded || !volumes[0].mounted;
}

static void load_web(char *rest) {
    char *value = option(rest, "PORT");
    u32 port = value ? decimal(value) : 80;
    if (needs_tcpip()) {
        return;
    }
    if (!port || port > 65535 || !web_start(port)) {
        print("The web server runs already\n");
    } else {
        print("The web server shows SYS:WEB. Others see it with MOZAIKA %u.%u.%u.%u\n", tcpip.address[0], tcpip.address[1],
                tcpip.address[2], tcpip.address[3]);
        append_log("Web server started");
    }
}

static void load_dns(void) {
    if (needs_tcpip()) {
        return;
    }
    if (dns_start()) {
        print("Names work now. HOST ADD SHOP 5 gives one to number 5\n");
        append_log("Server for names started");
    } else {
        print("DNS is loaded already\n");
    }
}

static void load_dhcp(char *rest) {
    char *value = option(rest, "FROM");
    u32 first = value ? decimal(value) : 100;
    value = option(rest, "TO");
    u32 last = value ? decimal(value) : 199;
    if (needs_tcpip()) {
        return;
    }
    if (!first || last > 254 || first > last) {
        print("From which number to which? For example: LOAD DHCP FROM=100 TO=199\n");
    } else if (dhcp_start(first, last)) {
        print("The others get their addresses with NET AUTO, from number %u to %u\n", first, last);
        append_log("Server for addresses started");
    } else {
        print("DHCP is loaded already\n");
    }
}

static void load(char *rest) {
    char *module = word(&rest);
    if (same(module, "MONITOR")) {
        show(MONITOR);
    } else if (same(module, "TCPIP")) {
        load_tcpip(rest);
    } else if (same(module, "DNS")) {
        load_dns();
    } else if (same(module, "DHCP")) {
        load_dhcp(rest);
    } else if (same(module, "HTTPD")) {
        load_web(rest);
    } else if (same(module, "NE2000") || same(module, "NE1000") || same(module, "WAVELAN")) {
        u32 port = 0x300, irq = 5;
        char *value = option(rest, "PORT");
        port = value ? hex(value) : port;
        value = option(rest, "INT");
        irq = value ? hex(value) : irq;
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
        print("Modules: NE2000, NE1000, WAVELAN, TCPIP, HTTPD, DNS, DHCP, MONITOR\n");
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
    if (tcpip.loaded) {
        print_address("TCP/IP address", tcpip.address);
        print_address("Mask", tcpip.mask);
        print_address("Gateway", tcpip.gateway);
        print("  Web server: %u requests\n", web_requests);
        if (dns_loaded) {
            print("  Names: yes, HOST shows them\n");
        }
        if (dhcp_first) {
            print("  Addresses: from %u to %u, LEASES shows them\n", dhcp_first, dhcp_last);
        }
    }
}

static void memory(char *rest) {
    (void) rest;
    print("Memory: %u KB, of these %u KB for the disk cache\n", memory_kib, cache_blocks * 4);
}

/* ---- Users ---- */

static int needs_users(void) {
    if (!volumes[0].mounted || !volumes[0].root) {
        print("Mount volume SYS first\n");
        return 0;
    }
    return 1;
}

/* USER ADD IVAN, USER DELETE IVAN, USER PASSWORD IVAN, or just USER */
static void manage_users(char *rest) {
    if (!needs_users()) {
        return;
    }
    char *what = word(&rest), *name = word(&rest), password[NAME];
    int user = user_find(name);
    if (!*what || same(what, "LIST")) {
        for (int i = 0; i < USERS; i++) {
            if (users[i].used) {
                print("  %s\n", users[i].name);
            }
        }
    } else if (!*name) {
        print("USER ADD name, USER DELETE name, USER PASSWORD name, or only USER for a list\n");
    } else if (same(what, "ADD")) {
        if (user >= 0) {
            print("There is a %s already\n", name);
            return;
        }
        read_password(password, sizeof password, "Password, may be empty: ");
        int error = user_add(name, password);
        if (error == BAD_NAME) {
            print("A name has 1 to 8 letters or digits\n");
        } else if (error) {
            print_colour(RED, "That did not work: %s\n", error == FULL ? "too many users" : error_text(error));
        } else {
            print("%s has the directory SYS:USERS\\%s and may read SYS:PUBLIC\n", users[user_find(name)].name, users[user_find(name)].name);
        }
    } else if (user < 0 || user == EVERYONE) {
        print("There is no user %s\n", name);
    } else if (same(what, "DELETE") && user != SUPERVISOR) {
        user_remove(user);
        print("Done. The files are still there\n");
    } else if (same(what, "PASSWORD")) {
        read_password(password, sizeof password, "New password: ");
        user_password(user, password);
        print("Done\n");
    } else {
        print("That does not work\n");
    }
}

/* GRANT RW IVAN VOL1:GAMES */
static void grant(char *rest) {
    char *right = word(&rest), *name = word(&rest), *path = word(&rest), *colon = path;
    int value = same(right, "R") ? READ : same(right, "RW") ? READ | WRITE : same(right, "NONE") ? NONE : -1;
    while (*colon && *colon != ':') {
        colon++;
    }
    if (value < 0 || !*colon) {
        print("GRANT R or RW or NONE, then a user or EVERYONE, then a directory. For example:\n  GRANT RW IVAN VOL1:GAMES\n");
        return;
    }
    if (!needs_users()) {
        return;
    }
    *colon++ = 0;
    Volume *v = volume_find(path);
    int user = user_find(name);
    Entry e;
    if (user < 0) {
        print("There is no user %s\n", name);
    } else if (user == SUPERVISOR) {
        print("SUPERVISOR may do everything\n");
    } else if (!v || !v->mounted) {
        print("There is no volume %s\n", path);
    } else if (*colon && (file_find(v, colon, &e) || !(e.attributes & DIRECTORY))) {
        print("There is no directory %s\n", colon);
    } else if (!right_set(user, v - volumes, colon, value)) {
        print("Too many rights, or the path is too long\n");
    } else {
        rights_print(user);
    }
}

static void list_rights(char *rest) {
    char *name = word(&rest);
    int one = user_find(name);
    if (*name && one < 0) {
        print("There is no user %s\n", name);
        return;
    }
    for (int i = 1; i <= EVERYONE; i++) {
        if (*name ? i == one : i == EVERYONE || (i < USERS && users[i].used)) {
            rights_print(i);
        }
    }
}

/* CONNECTIONS, or CONNECTIONS CLEAR 3 */
static void connections(char *rest) {
    char line[80];
    if (same(word(&rest), "CLEAR")) {
        print(session_clear((int) decimal(word(&rest)) - 1) ? "Done\n" : "There is no such connection\n");
        return;
    }
    for (int i = 0; i < SESSIONS; i++) {
        if (session_describe(i, line, sizeof line)) {
            print("  %s\n", line);
        }
    }
}

/* QUEUE, or QUEUE DELETE 3 */
static void list_queue(char *rest) {
    char line[80];
    if (same(word(&rest), "DELETE")) {
        print(print_cancel(decimal(word(&rest)), NULL) ? "There is no such job\n" : "Done\n");
        return;
    }
    for (int i = -1; i < 32; i++) {
        if (print_describe(i, line, sizeof line)) {
            print("  %s\n", line);
        }
    }
}

/* STARTUP, STARTUP ADD LOAD HTTPD, STARTUP DELETE 5: the lines that run at each start */
static void startup(char *rest) {
    static char text[1024];
    Entry file;
    u32 done = 0, number = 0;
    Volume *v = &volumes[0];
    char *what = word(&rest);
    if (!v->mounted) {
        print("Mount volume SYS first\n");
        return;
    }
    int error = file_find(v, startup_path, &file);
    if (!error) {
        error = file_read(v, &file, 0, text, sizeof text - 1, &done);
    }
    text[done] = 0;
    if (!error && same(what, "ADD") && *rest) {
        if (done && text[done - 1] != '\n') {
            done += format(text + done, sizeof text - done, "\r\n");
        }
        done += format(text + done, sizeof text - done, "%s\r\n", rest);
        error = done >= sizeof text - 1 ? FULL : file_replace(v, startup_path, text, done);
    }
    u32 unwanted = same(what, "DELETE") ? decimal(word(&rest)) : 0;
    char *to = text;
    for (char *line = text; !error && *line; ) {
        char *end = line;
        while (*end && *end != '\n') {
            end++;
        }
        u32 size = end - line + (*end != 0);
        if (++number != unwanted) {
            memcpy(to, line, size);
            to += size;
        }
        line += size;
    }
    *to = 0;
    if (!error && unwanted) {
        error = file_replace(v, startup_path, text, to - text);
    }
    if (error) {
        print_colour(RED, "That did not work: %s\n", error_text(error));
        return;
    }
    number = 0;
    for (char *line = text; *line; ) {
        char *end = line;
        while (*end && *end != '\r' && *end != '\n') {
            end++;
        }
        char *next = end;
        while (*next == '\r' || *next == '\n') {
            next++;
        }
        *end = 0;
        print("  %u  %s\n", ++number, line);
        line = next;
    }
}

static void tell_time(char *rest) {
    (void) rest;
    Time t = now();
    print("%u-%02u-%02u %02u:%02u:%02u\n", t.year, t.month, t.day, t.hour, t.minute, t.second);
}

static void manage_hosts(char *rest) {
    if (!volumes[0].mounted) {
        print("Mount volume SYS first\n");
        return;
    }
    char *what = word(&rest), *name = word(&rest);
    host_command(what, name, word(&rest));
}

static void list_leases(char *rest) { lease_command(word(&rest)); }

static void manage_mirror(char *rest) { mirror_command(word(&rest)); }

static void show_tape(char *rest) {
    (void) rest;
    tape_command();
}

static void backup(char *rest) { backup_command(word(&rest)); }

static void restore_files(char *rest) { restore_command(word(&rest)); }

static void set_console(char *rest) { line_command(word(&rest)); }

static void clear(char *rest) {
    (void) rest;
    clear_console();
}

static void go_down(char *rest) {
    (void) rest;
    if (!down) {
        down = 1;
        service_stop();
        append_log("Server %s went down", server_name);
        for (int i = 0; i < VOLUMES; i++) {
            take(&volumes[i].lock);         /* who writes may finish */
            volumes[i].mounted = 0;
            release(&volumes[i].lock);
        }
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
    {"BACKUP", "a volume onto the cassette: BACKUP SYS", backup},
    {"CLS", "clear the screen", clear},
    {"CONFIG", "name and network card", config},
    {"CONNECTIONS", "who is connected; CONNECTIONS CLEAR 3 ends number 3", connections},
    {"CONSOLE", "also on a terminal at a serial port: CONSOLE COM1, CONSOLE OFF", set_console},
    {"DOWN", "stop the server", go_down},
    {"EXIT", "restart with DOS, after DOWN", leave},
    {"GRANT", "let somebody use a directory: GRANT RW IVAN VOL1:GAMES", grant},
    {"HOST", "names for computers: HOST ADD SHOP 5, HOST DELETE SHOP", manage_hosts},
    {"LEASES", "who has which address; LEASES CLEAR forgets all", list_leases},
    {"LOAD", "NE2000, NE1000, WAVELAN, TCPIP, HTTPD, DNS, DHCP, MONITOR", load},
    {"MEMORY", "how much there is", memory},
    {"MIRROR", "all on two disks: MIRROR START, MIRROR STOP, MIRROR", manage_mirror},
    {"MOUNT", "open a volume: SYS, VOL1 or ALL", mount},
    {"NAME", "show the name of the server, or change it until the next start", set_name},
    {"QUEUE", "the printer and what waits for it; QUEUE DELETE 3 cancels job 3", list_queue},
    {"RESTORE", "from the cassette: RESTORE SYS, or one file: RESTORE SYS:PUBLIC\\A.TXT", restore_files},
    {"RIGHTS", "who may use what", list_rights},
    {"STARTUP", "what runs at each start; STARTUP ADD LOAD HTTPD, STARTUP DELETE 4", startup},
    {"TAPE", "what is on the cassette", show_tape},
    {"TIME", "date and time", tell_time},
    {"USER", "USER ADD IVAN, USER DELETE IVAN, USER PASSWORD IVAN, USER", manage_users},
    {"VOLUMES", "size and free space", list_volumes},
};

static void help(char *rest) {
    (void) rest;
    for (u32 i = 0; i < COUNT(commands); i++) {
        print("  %-12s %s\n", commands[i].name, commands[i].help);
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
    int error = file_find(&volumes[0], startup_path, &file);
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
    int error = make("NOVAK");
    return error ? error : file_replace(&volumes[0], startup_path, to, count);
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
        put_text(MONITOR, 3, 7, 60, PANEL, mirror == COMPLETE ? "Mirror           complete" : mirror ? "Mirror           copying" : "");
        put_text(MONITOR, 3, 8, 60, 0x1E, "Volume      Size, KB    Free, KB");
        for (int i = 0; i < VOLUMES; i++) {
            Volume *v = &volumes[i];
            if (v->mounted) {
                put_text(MONITOR, 3, y++, 60, PANEL, "%-8s  %10u  %10u", v->name, v->clusters * v->per_cluster / 2, v->free * v->per_cluster / 2);
            }
        }
        put_text(MONITOR, 3, 12, 60, 0x1E, "Users: %u", session_count());
        char line[80];
        y = 13;
        for (int i = 0; i < SESSIONS && y < 23; i++) {
            if (session_describe(i, line, sizeof line)) {
                put_text(MONITOR, 3, y++, 74, PANEL, "%s", line);
            }
        }
        while (y < 23) {
            put_text(MONITOR, 3, y++, 74, PANEL, "");
        }
        put_text(MONITOR, 0, 24, 80, 0x70, " Esc  back to the console");
        sleep(TICKS_PER_SECOND);
    }
}
