#include "kernel.h"

/*
 * An NE1000, an NE2000 or a card that works like them. Frames of Novak NetWork have the type 88B5h, then
 * 'N' 'V', the version and what they are about. FIND goes to everybody, each server answers HERE with its name.
 * What REQUEST holds is in service.c.
 */
#define VERSION 1
enum { FIND = 1, HERE = 2, REQUEST = 3 };
#define PACKETS 40

enum { COMMAND = 0, FIRST_PAGE = 1, LAST_PAGE = 2, BOUNDARY = 3, SEND_PAGE = 4, SEND_COUNT = 5, STATUS = 7, ADDRESS = 8, LENGTH = 10,
       RECEIVE_CONFIG = 12, SEND_CONFIG = 13, DATA_CONFIG = 14, MASK = 15, DATA = 16, RESET = 31 };
enum { GOT = 1, SENT = 2, SEND_ERROR = 8, OVERFLOW = 16 };
NetworkCard card;
static Lock using;
static u8 send_page, ring, ring_end;
static volatile u8 sending, news;
static const u8 on_send, on_news;
typedef struct { Packet *first, *last; } Queue;
enum { NOBODY, FILE_SERVICE, TCPIP, QUEUES };
static Packet packets[PACKETS], *spare;
static Queue queues[QUEUES];

static void set(u8 where, u8 value) { out8(card.port + where, value); }

static void on_interrupt(void) {
    u8 status = in8(card.port + STATUS);
    set(STATUS, status);
    if (status & (SENT | SEND_ERROR)) {
        sending = 0;
        if (status & SENT) {
            card.sent++;
        }
        wake(&on_send);
    }
    if (status & (GOT | OVERFLOW)) {
        news = 1;
        wake(&on_news);
    }
}

/* Between the memory of the card and ours. The count is even with an NE2000. */
static void begin(u16 address, u16 count, u8 how) {
    set(ADDRESS, address);
    set(ADDRESS + 1, address >> 8);
    set(LENGTH, count);
    set(LENGTH + 1, count >> 8);
    set(COMMAND, how);
}

static void fetch(u16 address, void *to, u32 count) {
    begin(address, (count + 1) & ~1, 0x0A);
    if (card.wide) {
        u32 words = (count + 1) / 2;
        __asm__ volatile("rep insw" : "+D"(to), "+c"(words) : "d"(card.port + DATA) : "memory");
    } else {
        __asm__ volatile("rep insb" : "+D"(to), "+c"(count) : "d"(card.port + DATA) : "memory");
    }
}

static void place(u16 address, const void *from, u32 count) {
    begin(address, (count + 1) & ~1, 0x12);
    if (card.wide) {
        u32 words = (count + 1) / 2;
        __asm__ volatile("rep outsw" : "+S"(from), "+c"(words) : "d"(card.port + DATA) : "memory");
    } else {
        __asm__ volatile("rep outsb" : "+S"(from), "+c"(count) : "d"(card.port + DATA) : "memory");
    }
}

int network_send(const u8 *frame, u32 size) {
    if (!card.loaded || size > LARGEST) {
        return 0;
    }
    take(&using);
    place(send_page << 8, frame, size);
    size = size < 60 ? 60 : size;
    set(SEND_PAGE, send_page);
    set(SEND_COUNT, size);
    set(SEND_COUNT + 1, size >> 8);
    u32 before = card.sent;
    sending = 1;
    set(COMMAND, 0x26);
    WAIT_WHILE(sending, &on_send, TICKS_PER_SECOND);
    release(&using);
    return card.sent != before;
}

void packet_free(Packet *packet) {
    packet->next = spare;
    spare = packet;
}

static Packet *next_of(Queue *queue, u32 most_ticks) {
    while (!queue->first) {
        if (!wait_for(queue, most_ticks) && most_ticks) {
            return NULL;
        }
    }
    Packet *packet = queue->first;
    queue->first = packet->next;
    return packet;
}

Packet *packet_take(void) { return next_of(&queues[FILE_SERVICE], 0); }
Packet *packet_take_ip(u32 most_ticks) { return next_of(&queues[TCPIP], most_ticks); }

/* Returns whom the frame is for. */
static int answer(const u8 *frame, u32 size) {
    if (!down && size >= 42 && frame[12] == 8 && (frame[13] == 0 || frame[13] == 6) && tcpip.loaded) {
        return TCPIP;
    }
    if (down || size < 18 || frame[12] != 0x88 || frame[13] != 0xB5 || frame[14] != 'N' || frame[15] != 'V' || frame[16] != VERSION) {
        return NOBODY;
    }
    if (frame[17] == FIND) {
        u8 reply[60];
        memset(reply, 0, sizeof reply);
        memcpy(reply, frame + 6, 6);
        memcpy(reply + 6, card.address, 6);
        memcpy(reply + 12, frame + 12, 5);
        reply[17] = HERE;
        copy((char *) reply + 18, server_name, sizeof server_name);
        network_send(reply, sizeof reply);
    }
    return frame[17] == REQUEST ? FILE_SERVICE : NOBODY;
}

static void receive(void *unused) {
    static Packet unwanted;             /* where frames go when there is no room */
    u8 next = ring + 1;
    (void) unused;
    for (;;) {
        WAIT_WHILE(!news, &on_news, 0);
        news = 0;
        for (;;) {
            take(&using);
            set(COMMAND, 0x62);
            u8 current = in8(card.port + 7);
            set(COMMAND, 0x22);
            if (next == current) {
                release(&using);
                break;
            }
            u8 header[4];
            fetch(next << 8, header, 4);
            Packet *packet = spare ? spare : &unwanted;
            u32 size = (header[2] | header[3] << 8) - 4;
            int good = (header[0] & 1) && size <= LARGEST && header[1] >= ring && header[1] < ring_end;
            if (good) {
                fetch((next << 8) + 4, packet->data, size);
                next = header[1];
                card.received++;
            } else {
                next = current;         /* the ring is damaged: start anew behind it */
                card.lost++;
            }
            set(BOUNDARY, next == ring ? ring_end - 1 : next - 1);
            card.lost += in8(card.port + 15);
            release(&using);
            if (good && packet == &unwanted) {
                card.lost++;
            } else if (good) {
                spare = packet->next;
                packet->next = NULL;
                packet->size = size;
                Queue *queue = &queues[answer(packet->data, size)];
                if (queue == queues) {
                    packet_free(packet);
                    continue;
                }
                if (queue->first) {
                    queue->last->next = packet;
                } else {
                    queue->first = packet;
                }
                queue->last = packet;
                wake(queue);
            }
        }
    }
}

int network_start(u16 port, u8 irq) {
    card.port = port;
    card.irq = irq;
    in8(port + RESET);
    set(COMMAND, 0x21);
    if ((in8(port + COMMAND) & 0x3F) != 0x21) {
        return 0;
    }
    /* Memory at 4000h that takes words is an NE2000 */
    static const char mark[] = "NOVAK";
    char seen[6];
    set(DATA_CONFIG, 0x49);
    card.wide = 1;
    set(FIRST_PAGE, 0x46);
    set(LAST_PAGE, 0x80);
    set(COMMAND, 0x22);
    place(0x4000, mark, 6);
    fetch(0x4000, seen, 6);
    if (memcmp(mark, seen, 6)) {
        card.wide = 0;
    }
    send_page = card.wide ? 0x40 : 0x20;
    ring = send_page + 6;
    ring_end = card.wide ? 0x80 : 0x40;
    set(COMMAND, 0x21);
    set(DATA_CONFIG, card.wide ? 0x49 : 0x48);
    set(FIRST_PAGE, ring);
    set(LAST_PAGE, ring_end);
    set(BOUNDARY, ring);
    set(RECEIVE_CONFIG, 4);
    set(SEND_CONFIG, 0);
    set(COMMAND, 0x22);
    u8 numbers[12];
    fetch(0, numbers, 12);
    for (int i = 0; i < 6; i++) {
        card.address[i] = numbers[card.wide ? i * 2 : i];
    }
    set(COMMAND, 0x61);
    for (int i = 0; i < 6; i++) {
        set(1 + i, card.address[i]);
    }
    set(7, ring + 1);
    set(COMMAND, 0x21);
    set(STATUS, 0xFF);
    listen(irq, on_interrupt);
    set(MASK, GOT | SENT | SEND_ERROR | OVERFLOW);
    set(COMMAND, 0x22);
    for (int i = 0; i < PACKETS; i++) {
        packet_free(&packets[i]);
    }
    card.loaded = 1;
    process_start("Network", receive, NULL);
    return 1;
}
