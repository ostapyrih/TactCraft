#include "kernel.h"

#define PORT 0x2C0
#define PER_BLOCK SECTORS_PER_BLOCK
#define BLOCK (PER_BLOCK * SECTOR)
#define MOST_BLOCKS 4000
#define BUCKETS 1024
#define NONE 0xFFFF

typedef struct { u32 key; u16 next; u8 valid, recent, loading; } Block;

extern u8 kernel_end[];
HardDisk disks[DISKS];
u32 memory_kib, cache_blocks, cache_used, cache_hits, cache_misses;
static Block blocks[MOST_BLOCKS];
static u16 buckets[BUCKETS];
static u32 hand;
static Lock controller;
static const u8 finished;
u8 mirror;
static u8 other[BLOCK];                 /* a block of disk 2, to compare */

static void on_disk(void) { wake(&finished); }

static u8 *data_of(Block *b) { return kernel_end + (b - blocks) * BLOCK; }

static void command(int disk, u32 first, u32 count, const void *address, u8 code) {
    u32 a = (u32) address;
    const u8 values[][2] = {{0, 0x80 + disk}, {3, count}, {4, first}, {5, first >> 8}, {6, first >> 16}, {8, a}, {9, a >> 8}, {10, a >> 16}, {2, code}};
    for (u32 i = 0; i < COUNT(values); i++) {
        out8(PORT + values[i][0], values[i][1]);
    }
}

static int transfer(int disk, u32 first, u32 count, void *address, int writing) {
    take(&controller);
    command(disk, first, count, address, writing ? 2 : 1);
    WAIT_WHILE(in8(PORT + 1) == 0xFF, &finished, 10 * TICKS_PER_SECOND);
    int status = in8(PORT + 1);
    release(&controller);
    return status == 0 ? OK : DISK_ERROR;
}

static void unlink(Block *b) {
    u16 *link = &buckets[b->key % BUCKETS], number = b - blocks;
    while (*link != number) {
        link = &blocks[*link].next;
    }
    *link = b->next;
}

/* The block of the cache that holds a sector, or NULL when the disk cannot be read. */
static Block *block_of(int disk, u32 sector) {
    u32 key = (u32) disk << 28 | sector / PER_BLOCK;
again:
    for (u16 i = buckets[key % BUCKETS]; i != NONE; i = blocks[i].next) {
        Block *b = &blocks[i];
        if (b->key == key) {
            if (b->loading) {
                wait_for(b, 0);
                goto again;
            }
            b->recent = 1;
            cache_hits++;
            return b;
        }
    }
    Block *b;
    for (;;) {                          /* the first one that nobody used since the hand came by */
        b = &blocks[hand];
        hand = (hand + 1) % cache_blocks;
        if (!b->loading && !b->recent) {
            break;
        }
        b->recent = 0;
    }
    if (b->valid) {
        unlink(b);
    } else {
        cache_used++;
    }
    b->key = key;
    b->next = buckets[key % BUCKETS];
    buckets[key % BUCKETS] = b - blocks;
    b->valid = b->loading = b->recent = 1;
    cache_misses++;
    u32 first = sector / PER_BLOCK * PER_BLOCK, count = PER_BLOCK;
    if (first + count > disks[disk].sectors) {
        count = disks[disk].sectors - first;
    }
    int error = transfer(disk, first, count, data_of(b), 0);
    b->loading = 0;
    if (error) {
        unlink(b);
        b->valid = b->recent = 0;
        cache_used--;
    }
    wake(b);
    return error ? NULL : b;
}

int disk_read(int disk, u32 sector, u32 offset, void *to, u32 count) {
    Block *b = sector < disks[disk].sectors ? block_of(disk, sector) : NULL;
    if (!b) {
        return DISK_ERROR;
    }
    memcpy(to, data_of(b) + sector % PER_BLOCK * SECTOR + offset, count);
    return OK;
}

/* Goes to the disk at once: a server must survive a power cut. */
int disk_write(int disk, u32 sector, u32 offset, const void *from, u32 count) {
    Block *b = sector < disks[disk].sectors ? block_of(disk, sector) : NULL;
    if (!b) {
        return DISK_ERROR;
    }
    u8 *data = data_of(b) + sector % PER_BLOCK * SECTOR;
    if (from) {
        memcpy(data + offset, from, count);
    } else {
        memset(data + offset, 0, count);
    }
    b->loading = 1;                     /* keeps the block in its place, and others from a half-written one */
    u32 sectors = (offset + count + SECTOR - 1) / SECTOR;
    int error = transfer(disk, sector, sectors, data, 1);
    if (disk == 0 && mirror && transfer(1, sector, sectors, data, 1)) {
        mirror_failed();
    }
    b->loading = 0;
    wake(b);
    return error;
}

int disk_copy_block(u32 sector) {
    u32 count = disks[0].sectors - sector < PER_BLOCK ? disks[0].sectors - sector : PER_BLOCK;
    Block *b = block_of(0, sector);
    if (!b) {
        mirror_failed();
        return 0;
    }
    b->loading = 1;                     /* nobody writes to it in between */
    int error = transfer(1, sector, count, other, 0);
    int differs = !error && memcmp(other, data_of(b), count * SECTOR);
    if (differs) {
        error = transfer(1, sector, count, data_of(b), 1);
    }
    b->loading = 0;
    wake(b);
    if (error) {
        mirror_failed();
    }
    return differs;
}

void disk_forget(int disk) {
    for (Block *b = blocks; b < blocks + cache_blocks; b++) {
        if (b->valid && !b->loading && b->key >> 28 == (u32) disk) {
            unlink(b);
            b->valid = b->recent = 0;
            cache_used--;
        }
    }
}

static void find_partition(int number) {
    HardDisk *disk = &disks[number];
    command(number, 0, 0, NULL, 3);
    if (in8(PORT + 7) != 0x80) {
        return;
    }
    disk->sectors = (in8(PORT + 12) | in8(PORT + 13) << 8) * in8(PORT + 14) * in8(PORT + 15);
    disk->there = disk->sectors > 0;
    u8 table[66];
    if (!disk->there || disk_read(number, 0, 446, table, sizeof table) || table[64] != 0x55 || table[65] != 0xAA) {
        return;
    }
    for (u8 *p = table; p < table + 64; p += 16) {
        if (p[4] == 4 || p[4] == 6 || p[4] == 0x0E) {
            memcpy(&disk->first, p + 8, 4);
            memcpy(&disk->count, p + 12, 4);
            return;
        }
    }
}

void disk_start(void) {
    u32 end = 0x200000;
    while (end < 0x1000000) {           /* what one writes stays only where there is memory */
        volatile u32 *probe = (u32 *) end;
        *probe = 0x5AA51234;
        if (*probe != 0x5AA51234) {
            break;
        }
        end += 0x100000;
    }
    memory_kib = end / 1024;
    cache_blocks = (end - (u32) kernel_end) / BLOCK;
    if (cache_blocks > MOST_BLOCKS) {
        cache_blocks = MOST_BLOCKS;
    }
    memset(buckets, 0xFF, sizeof buckets);
    listen(6, on_disk);
    for (int i = 0; i < DISKS; i++) {
        find_partition(i);
    }
}
