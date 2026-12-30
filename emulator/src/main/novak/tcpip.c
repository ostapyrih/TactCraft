#include "kernel.h"

/*
 * TCP/IP for servers: ARP, PING, questions to hosts.c and connections that others open. One process works on what comes in, those that serve
 * wait for it. Each connection sends up to WINDOW bytes and goes on when all of them have arrived.
 */
#define CONNECTIONS 8
#define LISTENERS 4
enum { FIN = 1, SYN = 2, RST = 4, PSH = 8, ACK = 16 };
enum { IP = 14, TCP = 34 };

Tcpip tcpip = {.mask = {255, 255, 255, 0}};
static Connection connections[CONNECTIONS];
static u16 listeners[LISTENERS];
static u16 packet_number;

static u32 get16(const u8 *p) { return p[0] << 8 | p[1]; }
static u32 get32(const u8 *p) { return get16(p) << 16 | get16(p + 2); }
static void put16(u8 *p, u32 value) {
    p[0] = value >> 8;
    p[1] = value;
}
static void put32(u8 *p, u32 value) {
    put16(p, value >> 16);
    put16(p + 2, value);
}

static u16 checksum(const u8 *p, u32 count, u32 sum) {
    for (; count > 1; count -= 2, p += 2) {
        sum += get16(p);
    }
    if (count) {
        sum += *p << 8;
    }
    while (sum >> 16) {
        sum = (sum & 0xFFFF) + (sum >> 16);
    }
    return ~sum;
}

int address_read(const char *text, u8 *address) {
    u8 read[4] = {192, 168, 1}, parts[4];
    int i = 0;
    for (; ; i++) {
        u32 value = 0, digits = 0;
        for (; *text >= '0' && *text <= '9'; text++, digits++) {
            value = value * 10 + *text - '0';
        }
        if (!digits || digits > 3 || value > 255) {
            return 0;
        }
        parts[i] = value;
        if (*text != '.' || i == 3) {
            break;
        }
        text++;
    }
    if (*text || i == 2) {
        return 0;
    }
    memcpy(read + 3 - i, parts, i + 1);
    memcpy(address, read, 4);
    return 1;
}

/* Everything of the frame but its data is written here. */
static void send_ip(u8 *frame, const u8 *mac, const u8 *to, int protocol, u32 count) {
    memcpy(frame, mac, 6);
    memcpy(frame + 6, card.address, 6);
    put16(frame + 12, 0x0800);
    memset(frame + IP, 0, 20);
    frame[IP] = 0x45;
    put16(frame + IP + 2, count + 20);
    put16(frame + IP + 4, ++packet_number);
    frame[IP + 8] = 64;
    frame[IP + 9] = protocol;
    memcpy(frame + IP + 12, tcpip.address, 4);
    memcpy(frame + IP + 16, to, 4);
    put16(frame + IP + 10, checksum(frame + IP, 20, 0));
    network_send(frame, IP + 20 + count);
}

static void send_segment(Connection *c, u8 flags, u32 number, const u8 *data, u32 count) {
    u8 frame[TCP + 24 + MSS + 2];
    u32 header = flags & SYN ? 24 : 20;
    memset(frame + TCP, 0, header);
    put16(frame + TCP, c->own_port);
    put16(frame + TCP + 2, c->port);
    put32(frame + TCP + 4, number);
    put32(frame + TCP + 8, c->expected);
    frame[TCP + 12] = header << 2;
    frame[TCP + 13] = flags;
    put16(frame + TCP + 14, WINDOW - c->in_size);
    if (flags & SYN) {
        put16(frame + TCP + 20, 0x0204);
        put16(frame + TCP + 22, MSS);
    }
    memcpy(frame + TCP + header, data, count);
    u32 sum = 6 + header + count;
    for (int i = 0; i < 4; i += 2) {
        sum += get16(tcpip.address + i) + get16(c->ip + i);
    }
    put16(frame + TCP + 16, checksum(frame + TCP, header + count, sum));
    send_ip(frame, c->mac, c->ip, 6, header + count);
}

/* All that is not acknowledged */
static void send_all(Connection *c) {
    c->sent_at = ticks;
    if (!c->open) {
        send_segment(c, SYN | ACK, c->first - 1, NULL, 0);
        return;
    }
    u32 number = c->first, at = 0, size = c->out_size;
    while (at < size && !c->reset) {
        u32 count = size - at < c->longest ? size - at : c->longest;
        send_segment(c, ACK | PSH, number + at, c->out + at, count);
        at += count;
    }
    if (c->closing) {
        send_segment(c, FIN | ACK, number + size, NULL, 0);
    }
}

static void drop(Connection *c) {
    c->reset = 1;
    if (!c->taken) {
        c->used = 0;
    }
    wake(c);
}

static void got_arp(const u8 *f, u32 size) {
    if (size >= 42) {
        address_seen(f + 28, f + 22);
    }
    if (size < 42 || get16(f + 20) != 1 || memcmp(f + 38, tcpip.address, 4)) {
        return;
    }
    u8 answer[60];
    memset(answer, 0, sizeof answer);
    memcpy(answer, f + 6, 6);
    memcpy(answer + 6, card.address, 6);
    memcpy(answer + 12, f + 12, 10);
    answer[21] = 2;
    memcpy(answer + 22, card.address, 6);
    memcpy(answer + 28, tcpip.address, 4);
    memcpy(answer + 32, f + 22, 10);
    network_send(answer, sizeof answer);
}

static void got_ping(const u8 *f, u32 count) {
    static u8 answer[LARGEST + 2];
    if (count < 8 || f[TCP] != 8) {
        return;
    }
    memcpy(answer + TCP, f + TCP, count);
    answer[TCP] = 0;
    put16(answer + TCP + 2, 0);
    put16(answer + TCP + 2, checksum(answer + TCP, count, 0));
    send_ip(answer, f + 6, f + IP + 12, 1, count);
}

/* A question for an address or a name */
static void got_datagram(const u8 *f, u32 count) {
    static u8 answer[TCP + 8 + LARGEST_ANSWER];
    static const u8 all[6] = {255, 255, 255, 255, 255, 255};
    u32 size = count < 8 ? 0 : get16(f + TCP + 4), port = get16(f + TCP + 2), to = get16(f + TCP);
    const u8 *mac = f + 6, *ip = f + IP + 12;
    if (size < 8 || size > count) {
        return;
    }
    const u8 *data = f + TCP + 8;
    if (port == 53) {
        size = dns_answer(data, size - 8, answer + TCP + 8);
    } else if (port == 67) {
        size = dhcp_answer(data, size - 8, answer + TCP + 8);
        ip = data + 24;                        /* the router that passed it on, or else everybody */
        to = 67;
        if (!get32(ip)) {
            ip = mac = all;
            to = 68;
        }
    } else {
        return;
    }
    if (size) {
        put16(answer + TCP, port);
        put16(answer + TCP + 2, to);
        put16(answer + TCP + 4, size + 8);
        put16(answer + TCP + 6, 0);
        send_ip(answer, mac, ip, 17, size + 8);
    }
}

static void got_segment(const u8 *f, u32 count) {
    u32 sum = 6 + count;
    for (int i = 0; i < 8; i += 2) {
        sum += get16(f + IP + 12 + i);
    }
    u32 header = count < 20 ? 0 : f[TCP + 12] >> 4 << 2;
    if (header < 20 || header > count || checksum(f + TCP, count, sum)) {
        return;
    }
    u32 number = get32(f + TCP + 4);
    const u8 *data = f + TCP + header;
    count -= header;
    u8 flags = f[TCP + 13];
    Connection *c = NULL, *unused = NULL;
    for (Connection *each = connections; each < connections + CONNECTIONS; each++) {
        if (!each->used) {
            unused = each;
        } else if (each->port == get16(f + TCP) && each->own_port == get16(f + TCP + 2) && !memcmp(each->ip, f + IP + 12, 4)) {
            c = each;
        }
    }
    if (c && c->reset) {
        return;
    }
    if (!c) {
        int listens = 0;
        for (int i = 0; i < LISTENERS; i++) {
            listens |= listeners[i] && listeners[i] == get16(f + TCP + 2);
        }
        if ((flags & RST) || (listens && !(flags & SYN))) {
            return;
        }
        static Connection refused;
        if (!listens) {                        /* nobody is there */
            c = &refused;
        } else if (unused) {
            c = unused;
        } else {
            return;                            /* the other one asks again */
        }
        memset(c, 0, __builtin_offsetof(Connection, out));
        memcpy(c->mac, f + 6, 6);
        memcpy(c->ip, f + IP + 12, 4);
        c->port = get16(f + TCP);
        c->own_port = get16(f + TCP + 2);
        c->expected = number + count + ((flags & (SYN | FIN)) != 0);
        if (c == &refused) {
            send_segment(c, RST | ACK, flags & ACK ? get32(f + TCP + 8) : 0, NULL, 0);
            return;
        }
        c->used = 1;
        c->first = ticks << 12 | 1;
        c->longest = MSS;
        if (header >= 24 && get16(f + TCP + 20) == 0x0204 && get16(f + TCP + 22) >= 64 && get16(f + TCP + 22) < MSS) {
            c->longest = get16(f + TCP + 22);
        }
        send_all(c);
        return;
    }
    if (flags & RST) {
        drop(c);
        return;
    }
    if (flags & SYN) {
        if (!c->open) {
            send_all(c);
        }
        return;
    }
    if (!(flags & ACK)) {
        return;
    }
    if (!c->open) {
        c->open = 1;
        c->tries = 0;
        tcpip.connections++;
        wake(connections);
    }
    u32 arrived = get32(f + TCP + 8) - c->first, sent = c->out_size + c->closing;
    if (arrived && arrived <= sent) {
        if (arrived > c->out_size) {
            arrived = c->out_size;
            c->closing = 0;
            c->closed = 1;
            c->first++;
        }
        c->first += arrived;
        c->out_size -= arrived;
        for (u32 i = 0; i < c->out_size; i++) {
            c->out[i] = c->out[i + arrived];
        }
        c->sent_at = ticks;
        c->tries = 0;
        wake(c);
    }
    if (count || (flags & FIN)) {
        if (number == c->expected && count <= WINDOW - c->in_size && !c->ended) {
            memcpy(c->in + c->in_size, data, count);
            c->in_size += count;
            c->expected += count;
            if (flags & FIN) {
                c->expected++;
                c->ended = 1;
            }
            wake(c);
        }
        send_segment(c, ACK, c->first + c->out_size + c->closing, NULL, 0);
    }
}

static void tcpip_run(void *unused) {
    (void) unused;
    for (;;) {
        int busy = 0;
        for (Connection *c = connections; c < connections + CONNECTIONS; c++) {
            busy |= c->used;
        }
        Packet *packet = packet_take_ip(busy ? 4 : 0);
        if (packet) {
            const u8 *f = packet->data;
            u32 length = get16(f + IP + 2);
            if (f[13] == 6) {
                got_arp(f, packet->size);
            } else if (f[IP] == 0x45 && (!memcmp(f + IP + 16, tcpip.address, 4)
                        || (f[IP + 9] == 17 && get32(f + IP + 16) == 0xFFFFFFFF)) && !(get16(f + IP + 6) & 0x3FFF)
                    && length >= 20 && length + IP <= packet->size) {
                if (f[IP + 9] == 6) {
                    got_segment(f, length - 20);
                } else if (f[IP + 9] == 1) {
                    got_ping(f, length - 20);
                } else if (f[IP + 9] == 17) {
                    got_datagram(f, length - 20);
                }
            }
            packet_free(packet);
        }
        for (Connection *c = connections; c < connections + CONNECTIONS; c++) {
            if (!c->used || c->reset || ticks - c->sent_at < 14u << (c->tries < 3 ? c->tries : 3)) {
                continue;
            }
            if (!c->open || c->out_size || c->closing) {
                if (++c->tries > 8) {
                    drop(c);
                } else {
                    send_all(c);
                }
            }
        }
    }
}

/* ---- For servers ---- */

int tcp_listen(u16 port) {
    int unused = -1;
    for (int i = 0; i < LISTENERS; i++) {
        if (listeners[i] == port) {
            return 0;
        }
        if (!listeners[i]) {
            unused = i;
        }
    }
    if (unused >= 0) {
        listeners[unused] = port;
    }
    return unused >= 0;
}

Connection *tcp_accept(u16 port) {
    for (;;) {
        for (Connection *c = connections; c < connections + CONNECTIONS; c++) {
            if (c->used && c->open && !c->taken && c->own_port == port) {
                c->taken = 1;
                return c;
            }
        }
        wait_for(connections, 0);
    }
}

u32 tcp_read(Connection *c, void *to, u32 size, u32 most_ticks) {
    while (!c->in_size && !c->ended && !c->reset) {
        if (!wait_for(c, most_ticks)) {
            return 0;
        }
    }
    u32 count = c->in_size < size ? c->in_size : size;
    memcpy(to, c->in, count);
    c->in_size -= count;
    for (u32 i = 0; i < c->in_size; i++) {
        c->in[i] = c->in[i + count];
    }
    return count;
}

int tcp_write(Connection *c, const void *from, u32 count) {
    const u8 *data = from;
    while (count && !c->reset) {
        u32 part = count < WINDOW ? count : WINDOW;
        memcpy(c->out, data, part);
        c->out_size = part;
        c->tries = 0;
        send_all(c);
        while (c->out_size && !c->reset) {
            wait_for(c, 0);
        }
        data += part;
        count -= part;
    }
    return !c->reset;
}

void tcp_close(Connection *c) {
    if (!c->reset) {
        c->closing = 1;
        c->tries = 0;
        send_all(c);
    }
    u32 until = ticks + 10 * TICKS_PER_SECOND;
    while (!c->reset && !(c->closed && c->ended) && (int) (until - ticks) > 0) {
        c->in_size = 0;
        wait_for(c, TICKS_PER_SECOND);
    }
    c->used = 0;
}

void tcpip_start(void) {
    tcpip.loaded = 1;
    process_start("TCP/IP", tcpip_run, NULL);
}
