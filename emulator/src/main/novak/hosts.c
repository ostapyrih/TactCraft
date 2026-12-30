#include "kernel.h"

/*
 * Names and addresses for the network. DNS answers with the names in SYSTEM/HOSTS.TXT:
 *     192.168.1.5  SHOP
 * DHCP gives out addresses and remembers in SYSTEM/LEASES.TXT who has which, so that everybody keeps his own:
 *     192.168.1.100  00:00:1B:01:02:03
 * Those who chose a number of their own are there, too, as soon as the server hears of them.
 */
#define HOSTS 64
#define HOST_NAME 32
#define LEASES 200
#define HOSTS_FILE "SYSTEM/HOSTS.TXT"
#define LEASES_FILE "SYSTEM/LEASES.TXT"
enum { DISCOVER = 1, OFFER, REQUEST, DECLINE, ACKNOWLEDGE, REFUSE };

typedef struct { u8 ip[4]; char name[HOST_NAME]; } Host;     /* unused without a name */
typedef struct { u8 used, ip[4], mac[6]; u32 seen; } Lease;

u8 dns_loaded, dhcp_first, dhcp_last;
static Host hosts[HOSTS];
static Lease leases[LEASES];
static u8 hosts_read;
static u32 seen;
static u8 changed;
static const u8 nobody[6];

/* ---- Files ---- */

static char *read_file(const char *path) {
    static char text[8192];
    Entry file;
    u32 done = 0;
    if (!file_find(&volumes[0], path, &file)) {
        file_read(&volumes[0], &file, 0, text, sizeof text - 1, &done);
    }
    text[done] = 0;
    return text;
}

/* The next word of a line, or "" at its end */
static char *next_word(char **at) {
    char *start = *at;
    while (*start == ' ' || *start == '\t') {
        start++;
    }
    char *end = start;
    while (*end > ' ') {
        end++;
    }
    static char word[HOST_NAME];
    u32 size = end - start < HOST_NAME - 1 ? end - start : HOST_NAME - 1;
    memcpy(word, start, size);
    word[size] = 0;
    *at = end;
    return word;
}

static char *next_line(char *at) {
    while (*at && *at != '\n') {
        at++;
    }
    return *at ? at + 1 : at;
}

static Host *find_host(const char *name) {
    for (Host *h = hosts; h < hosts + HOSTS; h++) {
        if (*h->name && same(h->name, name)) {
            return h;
        }
    }
    return NULL;
}

static int is_name(const char *name) {
    int letters = 0;
    for (const char *c = name; *c; c++) {
        char u = upper(*c);
        letters |= u >= 'A' && u <= 'Z';
        if (!((u >= 'A' && u <= 'Z') || (u >= '0' && u <= '9') || u == '-' || u == '_' || (u == '.' && c != name && c[1] && c[1] != '.'))) {
            return 0;
        }
    }
    return letters;
}

/* The same name again gets the new address. */
static int set_host(const char *name, const u8 *ip) {
    Host *h = find_host(name);
    for (int i = 0; !h && i < HOSTS; i++) {
        h = *hosts[i].name ? NULL : &hosts[i];
    }
    if (!h) {
        return 0;
    }
    copy(h->name, name, HOST_NAME);
    for (char *c = h->name; *c; c++) {
        *c = upper(*c);
    }
    memcpy(h->ip, ip, 4);
    return 1;
}

static void read_hosts(void) {
    if (hosts_read) {
        return;
    }
    hosts_read = 1;
    for (char *line = read_file(HOSTS_FILE); *line; line = next_line(line)) {
        u8 ip[4];
        char *at = line;
        if (address_read(next_word(&at), ip)) {
            char *name = next_word(&at);
            if (is_name(name)) {
                set_host(name, ip);
            }
        }
    }
}

static int save_hosts(void) {
    static char text[HOSTS * (HOST_NAME + 20)];
    u32 count = 0;
    for (Host *h = hosts; h < hosts + HOSTS; h++) {
        if (*h->name) {
            count += format(text + count, sizeof text - count, "%u.%u.%u.%u  %s\r\n", h->ip[0], h->ip[1], h->ip[2], h->ip[3], h->name);
        }
    }
    return file_replace(&volumes[0], HOSTS_FILE, text, count);
}

/* HOST ADD SHOP 1.5, HOST DELETE SHOP, or just HOST */
void host_command(const char *what, const char *name, const char *address) {
    u8 ip[4];
    read_hosts();
    if (same(what, "ADD")) {
        if (!is_name(name) || strlen(name) >= HOST_NAME) {
            print("A name has letters, digits, dots and hyphens, for example HOST ADD SHOP 5\n");
            return;
        }
        if (!address_read(address, ip)) {
            print("Which address? HOST ADD %s 5, or 2.5 for number 5 in network 2\n", name);
            return;
        }
        if (!set_host(name, ip)) {
            print("There is room for only %u names\n", HOSTS);
            return;
        }
    } else if (same(what, "DELETE")) {
        Host *h = find_host(name);
        if (!h) {
            print("There is no name %s\n", name);
            return;
        }
        *h->name = 0;
    } else if (*what) {
        print("HOST ADD name address, HOST DELETE name, or only HOST for a list\n");
        return;
    }
    if (*what) {
        int error = save_hosts();
        if (error) {
            print_colour(RED, "The names cannot be saved: %s\n", error_text(error));
        }
    }
    for (Host *h = hosts; h < hosts + HOSTS; h++) {
        if (*h->name) {
            print("  %-20s %u.%u.%u.%u\n", h->name, h->ip[0], h->ip[1], h->ip[2], h->ip[3]);
        }
    }
    if (tcpip.loaded) {
        print("  %-20s %u.%u.%u.%u  this server\n", server_name, tcpip.address[0], tcpip.address[1], tcpip.address[2], tcpip.address[3]);
    }
    if (!dns_loaded) {
        print("The others can use the names after LOAD DNS\n");
    }
}

int dns_start(void) {
    if (dns_loaded) {
        return 0;
    }
    read_hosts();
    dns_loaded = 1;
    return 1;
}

/* ---- DNS: `count` bytes of a question at f. The answer goes into `to`; returns its size. ---- */

u32 dns_answer(const u8 *f, u32 count, u8 *to) {
    char name[HOST_NAME];
    u32 at = 12, size = 0;
    if (!dns_loaded || count < 17 || count > 300 || (f[2] & 0xF8) || f[4] || f[5] != 1) {
        return 0;
    }
    while (at < count && f[at]) {
        u32 length = f[at++];
        if (length > 63 || at + length >= count) {
            return 0;
        }
        for (u32 i = 0; i <= length; i++) {                  /* what is too long is no name of ours */
            char c = i < length ? f[at + i] : '.';
            if (size < HOST_NAME) {
                name[size++] = c;
            }
        }
        at += length;
    }
    if (at + 5 > count || !size) {
        return 0;
    }
    name[size - 1] = 0;
    int address = !f[at + 1] && f[at + 2] == 1;
    at += 5;
    Host *h = find_host(name);
    const u8 *ip = h ? h->ip : same(name, server_name) ? tcpip.address : NULL;
    memcpy(to, f, at);
    memset(to + 2, 0, 10);
    to[2] = 0x84 | (f[2] & 1);                               /* an answer, by who has to know it */
    to[3] = ip ? 0 : 3;
    to[5] = 1;
    if (ip && address) {
        static const u8 record[] = {0xC0, 12, 0, 1, 0, 1, 0, 0, 0, 60, 0, 4};
        to[7] = 1;
        memcpy(to + at, record, sizeof record);
        memcpy(to + at + sizeof record, ip, 4);
        at += sizeof record + 4;
    }
    return at;
}

/* ---- DHCP ---- */

static void save_leases(void *unused) {
    static char text[LEASES * 40];
    (void) unused;
    for (;;) {
        while (!changed) {
            wait_for(leases, 0);
        }
        changed = 0;
        u32 count = 0;
        for (Lease *l = leases; l < leases + LEASES; l++) {
            if (l->used) {
                count += format(text + count, sizeof text - count, "%u.%u.%u.%u  %02x:%02x:%02x:%02x:%02x:%02x\r\n", l->ip[0], l->ip[1],
                        l->ip[2], l->ip[3], l->mac[0], l->mac[1], l->mac[2], l->mac[3], l->mac[4], l->mac[5]);
            }
        }
        if (!down && file_replace(&volumes[0], LEASES_FILE, text, count)) {
            append_log("The addresses given out cannot be saved");
        }
    }
}

static Lease *lease_at(const u8 *ip) {
    for (Lease *l = leases; l < leases + LEASES; l++) {
        if (l->used && !memcmp(l->ip, ip, 4)) {
            return l;
        }
    }
    return NULL;
}

static int is_nobody(const Lease *l) {
    return !memcmp(l->mac, nobody, 6);
}

/* Whether the address is one that this server may give out */
static int is_allowed(const u8 *ip) {
    if (ip[3] < dhcp_first || ip[3] > dhcp_last || !memcmp(ip, tcpip.address, 4)) {
        return 0;
    }
    for (Host *h = hosts; h < hosts + HOSTS; h++) {          /* those with names are chosen by hand */
        if (*h->name && !memcmp(h->ip, ip, 4)) {
            return 0;
        }
    }
    return 1;
}

static Lease *lease_make(const u8 *ip, const u8 *mac) {
    Lease *l = lease_at(ip);
    for (int i = 0; !l && i < LEASES; i++) {
        l = leases[i].used ? NULL : &leases[i];
    }
    if (!l) {
        l = leases;                                          /* the one that nobody asked about for the longest time */
        for (Lease *other = leases; other < leases + LEASES; other++) {
            l = other->seen < l->seen ? other : l;
        }
    }
    l->used = 1;
    memcpy(l->ip, ip, 4);
    memcpy(l->mac, mac, 6);
    l->seen = ++seen;
    changed = 1;
    wake(leases);
    return l;
}

/* An address in the network of `near`: the one from last time, the wanted one, a new one, or the oldest */
static Lease *lease_for(const u8 *mac, const u8 *near, const u8 *wish) {
    u8 ip[4];
    Lease *oldest = NULL;
    for (Lease *l = leases; l < leases + LEASES; l++) {
        if (l->used && !memcmp(l->ip, near, 3) && is_allowed(l->ip)) {
            if (!memcmp(l->mac, mac, 6)) {
                l->seen = ++seen;
                return l;
            }
            oldest = !is_nobody(l) && (!oldest || l->seen < oldest->seen) ? l : oldest;
        }
    }
    if (wish && !memcmp(wish, near, 3) && is_allowed(wish) && !lease_at(wish)) {
        return lease_make(wish, mac);
    }
    memcpy(ip, near, 4);
    for (u32 last = dhcp_first; last <= dhcp_last; last++) {
        ip[3] = last;
        if (is_allowed(ip) && !lease_at(ip)) {
            return lease_make(ip, mac);
        }
    }
    if (oldest) {
        memcpy(ip, oldest->ip, 4);
        return lease_make(ip, mac);
    }
    return NULL;
}

/* Somebody speaks from this address. */
void address_seen(const u8 *ip, const u8 *mac) {
    if (dhcp_first && !memcmp(ip, tcpip.address, 3) && is_allowed(ip) && (!lease_at(ip) || is_nobody(lease_at(ip)))) {
        lease_make(ip, mac);
    }
}

static u8 *add_option(u8 *to, u8 number, const u8 *value) {
    *to++ = number;
    *to++ = 4;
    memcpy(to, value, 4);
    return to + 4;
}

/* `count` bytes of a question at f; `to` gets the answer of the returned size. */
u32 dhcp_answer(const u8 *f, u32 count, u8 *to) {
    static const u8 cookie[] = {0x63, 0x82, 0x53, 0x63}, forever[] = {255, 255, 255, 255}, nothing[4];
    const u8 *wish = NULL, *server = NULL, *mac = f + 28, *relay = f + 24;
    u8 kind = 0;
    if (!dhcp_first || count < 244 || f[0] != 1 || f[2] != 6 || memcmp(f + 236, cookie, 4)) {
        return 0;
    }
    for (u32 at = 240; at + 1 < count && f[at] != 255; ) {
        if (!f[at]) {
            at++;
            continue;
        }
        u32 size = f[at + 1];
        if (at + 2 + size > count) {
            return 0;
        }
        if (f[at] == 53 && size == 1) {
            kind = f[at + 2];
        } else if (f[at] == 50 && size == 4) {
            wish = f + at + 2;
        } else if (f[at] == 54 && size == 4) {
            server = f + at + 2;
        }
        at += 2 + size;
    }
    int far = memcmp(relay, nothing, 4) != 0;
    const u8 *near = far ? relay : tcpip.address;
    if (server && memcmp(server, tcpip.address, 4)) {
        return 0;                                            /* it has chosen another server */
    }
    if (!wish && memcmp(f + 12, nothing, 4)) {
        wish = f + 12;
    }
    if (kind == DECLINE) {
        Lease *l = wish ? lease_at(wish) : NULL;
        if (l && !memcmp(l->mac, mac, 6)) {
            lease_make(wish, nobody);
            append_log("Address %u.%u.%u.%u is in use already", wish[0], wish[1], wish[2], wish[3]);
        }
        return 0;
    }
    if (kind != DISCOVER && kind != REQUEST) {
        return 0;
    }
    Lease *l = lease_for(mac, near, wish);
    if (!l) {
        append_log("No address is left");
        return 0;
    }
    int refused = kind == REQUEST && (!wish || memcmp(wish, l->ip, 4));
    memset(to, 0, 300);
    to[0] = 2;
    to[1] = 1;
    to[2] = 6;
    memcpy(to + 4, f + 4, 4);
    memcpy(to + 10, f + 10, 2);
    memcpy(to + 24, f + 24, 20);
    memcpy(to + 236, cookie, 4);
    u8 *at = to + 240;
    *at++ = 53;
    *at++ = 1;
    *at++ = refused ? REFUSE : kind == DISCOVER ? OFFER : ACKNOWLEDGE;
    at = add_option(at, 54, tcpip.address);
    if (!refused) {
        memcpy(to + 16, l->ip, 4);
        at = add_option(at, 51, forever);
        at = add_option(at, 1, tcpip.mask);
        if (far || memcmp(tcpip.gateway, nothing, 4)) {
            at = add_option(at, 3, far ? relay : tcpip.gateway);
        }
        if (dns_loaded) {
            at = add_option(at, 6, tcpip.address);
        }
    }
    *at = 255;
    return 300;
}

int dhcp_start(u32 first, u32 last) {
    if (dhcp_first) {
        return 0;
    }
    read_hosts();
    for (char *line = read_file(LEASES_FILE); *line; line = next_line(line)) {
        u8 ip[4], mac[6];
        char *at = line;
        if (!address_read(next_word(&at), ip)) {
            continue;
        }
        const char *c = next_word(&at);
        int digits = 0;
        for (; *c && digits < 12; c++) {
            if (*c != ':') {
                char u = upper(*c);
                mac[digits / 2] = mac[digits / 2] << 4 | (u >= 'A' ? u - 'A' + 10 : u - '0');
                digits++;
            }
        }
        if (digits == 12) {
            lease_make(ip, mac);
        }
    }
    changed = 0;
    dhcp_last = last;
    dhcp_first = first;
    process_start("Addresses", save_leases, NULL);
    return 1;
}

/* LEASES, or LEASES CLEAR to forget all */
void lease_command(const char *what) {
    if (!dhcp_first) {
        print("This server gives out addresses after LOAD DHCP\n");
        return;
    }
    if (same(what, "CLEAR")) {
        memset(leases, 0, sizeof leases);
        changed = 1;
        wake(leases);
    }
    int count = 0;
    for (Lease *l = leases; l < leases + LEASES; l++) {
        if (l->used) {
            count++;
            print("  %u.%u.%u.%u  ", l->ip[0], l->ip[1], l->ip[2], l->ip[3]);
            if (is_nobody(l)) {
                print("in use by somebody\n");
            } else {
                print("%02x:%02x:%02x:%02x:%02x:%02x\n", l->mac[0], l->mac[1], l->mac[2], l->mac[3], l->mac[4], l->mac[5]);
            }
        }
    }
    print("Addresses in use: %u\n", count);
}
