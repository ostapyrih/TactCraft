#include "kernel.h"

/*
 * The second disk as a mirror of the first one: everything is written to both. Sector 1 of each, which DOS leaves
 * alone, says which disks belong together and how often the server has started with them. DOS writes only to the
 * first disk, so each start compares what is in use and copies what differs, while the server works.
 * The new disk becomes the first one simply by putting it into the upper bay: it starts DOS and the server, too.
 */
#define MARK_SECTOR 1
#define MARK "NOVAK MIRROR"

typedef struct { char text[12]; u32 id, starts; } Mark;      /* starts: 0 while the copy is not complete */

static u32 copied, blocks, different;                        /* of blocks */
static u8 broken;

static int mark_read(int disk, Mark *mark) {
    return disks[disk].there && !disk_read(disk, MARK_SECTOR, 0, mark, sizeof *mark) && !memcmp(mark->text, MARK, sizeof mark->text);
}

static int mark_write(int disk, u32 id, u32 starts) {
    Mark mark;
    memcpy(mark.text, MARK, sizeof mark.text);
    mark.id = id;
    mark.starts = starts;
    return disk_write(disk, MARK_SECTOR, 0, &mark, sizeof mark);
}

static int is_used_sector(const Volume *v, u32 sector) {
    if (sector < v->data) {
        return 1;
    }
    u32 cluster = (sector - v->data) / v->per_cluster + 2;
    u16 next = 1;
    return cluster < v->clusters + 2 && (disk_read(0, v->fat + cluster / 256, cluster % 256 * 2, &next, 2) || next);
}

/* A cluster can be smaller than a block, and does not begin with one. */
static int is_used(const Volume *v, u32 first) {
    for (u32 i = 0; i < SECTORS_PER_BLOCK; i++) {
        if ((i == 0 || first + i < v->data || (first + i - v->data) % v->per_cluster == 0) && is_used_sector(v, first + i)) {
            return 1;
        }
    }
    return 0;
}

static void copy_run(void *unused) {
    (void) unused;
    const Volume *v = &volumes[0];
    /* The first block has the mark of a complete copy, so it comes last. */
    for (copied = 1; mirror && v->mounted && copied < blocks; copied++) {
        if (is_used(v, copied * SECTORS_PER_BLOCK)) {
            different += disk_copy_block(copied * SECTORS_PER_BLOCK);
        } else if (copied % 256 == 0) {
            sleep(1);
        }
    }
    if (mirror && v->mounted) {
        disk_copy_block(0);
        if (mirror) {
            mirror = COMPLETE;
            print("Disk 2 is the same as disk 1 now, %u KB were different\n", different * SECTORS_PER_BLOCK / 2);
            append_log("Mirror complete, %u KB were different", different * SECTORS_PER_BLOCK / 2);
        }
    }
}

static int begin(u32 id, u32 starts) {
    int error = mark_write(1, id, 0);
    if (!error) {
        error = mark_write(0, id, starts);
    }
    if (error) {
        return error;
    }
    blocks = (volumes[0].data + volumes[0].clusters * volumes[0].per_cluster + SECTORS_PER_BLOCK - 1) / SECTORS_PER_BLOCK;
    copied = different = 0;
    disk_forget(1);
    mirror = COPYING;
    process_start("Mirror", copy_run, NULL);
    return OK;
}

/* When volume SYS gets mounted, before anything is written to it */
void mirror_mount(void) {
    Mark first, second;
    if (mirror || !mark_read(0, &first)) {
        return;
    }
    if (!first.starts) {
        print_colour(RED, "Disk 1 is a copy that was never finished. Put the other disk of the pair there\n");
        return;
    }
    if (!disks[1].there) {
        print_colour(YELLOW, "The mirror is missing: there is no disk 2. The server works without it\n");
    } else if (!mark_read(1, &second) || second.id != first.id) {
        print_colour(YELLOW, "Disk 2 is not the mirror of disk 1. MIRROR START makes it one and deletes all on it\n");
    } else if (second.starts > first.starts) {
        print_colour(RED, "Disk 2 is newer than disk 1, so nothing gets copied. Put disk 2 into the upper bay,\nor type MIRROR START to overwrite it\n");
        broken = 1;
        return;                                              /* it stays the older one */
    } else if (disks[1].sectors >= disks[0].sectors && !begin(first.id, first.starts + 1)) {
        print("Disk 2 is the mirror of disk 1\n");
        return;
    }
    mark_write(0, first.id, first.starts + 1);
}

/* Whether disk 2 is no volume of its own */
int mirror_has(int disk) {
    Mark first, second;
    return disk == 1 && (mirror || (mark_read(0, &first) && mark_read(1, &second) && second.id == first.id));
}

void mirror_failed(void) {
    mirror = ALONE;
    broken = 1;
    print_colour(RED, "Disk 2 does not work. The server goes on without the mirror\n");
}

/* MIRROR, MIRROR START, MIRROR STOP */
void mirror_command(const char *what) {
    char answer[8];
    if (!volumes[0].mounted) {
        print("Mount volume SYS first\n");
    } else if (same(what, "START")) {
        if (mirror) {
            print("Disk 2 is the mirror already\n");
            return;
        }
        if (!disks[1].there || disks[1].sectors < disks[0].sectors) {
            print(disks[1].there ? "Disk 2 is too small\n" : "The server needs a second disk for this\n");
            return;
        }
        print_colour(YELLOW, "This deletes everything on disk 2, with its volume VOL1.\n");
        read_line(answer, sizeof answer, "Type YES to go on: ");
        if (!same(answer, "YES")) {
            return;
        }
        if (volumes[1].mounted) {
            service_forget(1);
            take(&volumes[1].lock);
            volumes[1].mounted = 0;
            release(&volumes[1].lock);
        }
        int error = begin(ticks ^ now().second << 24 ^ now().minute << 16 ^ now().day << 8, 1);
        if (error) {
            print_colour(RED, "That did not work: %s\n", error_text(error));
            return;
        }
        broken = 0;
        print("The server copies disk 1 now and goes on working. MIRROR shows how far it is\n");
        append_log("Mirror started");
    } else if (same(what, "STOP")) {
        if (!mirror) {
            print("There is no mirror\n");
            return;
        }
        if (mirror == COPYING) {
            print("The copy is not finished yet, so disk 2 cannot be used alone\n");
            return;
        }
        mirror = ALONE;
        disk_write(0, MARK_SECTOR, 0, NULL, sizeof(Mark));
        disk_write(1, MARK_SECTOR, 0, NULL, sizeof(Mark));
        print("Disk 2 is a copy for itself now. It becomes VOL1 at the next start\n");
        append_log("Mirror stopped");
    } else if (mirror == COPYING) {
        print("Comparing and copying disk 2: %u %%\n", copied / (blocks / 100 + 1));
    } else {
        print(mirror ? "Disk 2 is the mirror of disk 1. All is on both\n"
                : broken ? "The mirror does not work. The messages at the start say why\n"
                : "No mirror. MIRROR START makes disk 2 a copy of disk 1 that is always up to date\n");
    }
}
