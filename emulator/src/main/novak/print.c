#include "kernel.h"

/*
 * The printer at LPT1 of the server. What clients print is kept in files, SYS:SYSTEM\QUEUE\00000001.PRN and so on, until
 * the printer has all of it, so nothing is lost when there is no paper or the server is switched off.
 */
#define JOBS 32
#define QUEUE "SYSTEM\\QUEUE"
#define PORT 0x378
#define QUIET (5 * TICKS_PER_SECOND)           /* so long after the last character a job is complete */

enum { UNUSED, COMING, WAITING, PRINTING };
typedef struct { u8 state, cancelled; u16 session; u32 number, touched; char owner[NAME]; Entry file; } PrintJob;

static PrintJob jobs[JOBS];
static u32 last_number;
static Lock changing;

static void path_of(const PrintJob *job, char *path, u32 size) { format(path, size, QUEUE "\\%08u.PRN", job->number); }

static const char *trouble(void) {
    out8(PORT, 0x5A);
    if (in8(PORT) != 0x5A) {
        return "no printer port";
    }
    u8 status = in8(PORT + 1);
    if (!(status & 0x10)) {
        return "switched off";
    }
    if (status & 0x20) {
        return status & 8 ? "not connected" : "no paper";
    }
    return status & 8 ? NULL : "error";
}

static void remove(PrintJob *job) {
    char path[40];
    path_of(job, path, sizeof path);
    file_delete(&volumes[0], path);
    job->state = UNUSED;
}

int print_data(int session, const char *owner, const void *data, u32 count) {
    PrintJob *job = NULL, *unused = NULL;
    int error = OK;
    u32 done;
    take(&changing);
    for (PrintJob *each = jobs; each < jobs + JOBS; each++) {
        if (each->state == COMING && each->session == session) {
            job = each;
        } else if (!each->state && !unused) {
            unused = each;
        }
    }
    if (!job) {
        if (!unused) {
            release(&changing);
            return FULL;
        }
        job = unused;
        *job = (PrintJob) {.session = session, .number = ++last_number, .touched = ticks};
        copy(job->owner, owner, NAME);
        char path[40];
        path_of(job, path, sizeof path);
        error = file_create(&volumes[0], path, ARCHIVE, &job->file);
        if (!error) {
            job->state = COMING;
        }
    }
    if (!error && !job->cancelled) {
        error = file_write(&volumes[0], &job->file, job->file.size, data, count, &done);
        if (!error) {
            error = file_save(&volumes[0], &job->file, 0);
        }
    }
    job->touched = ticks;
    wake(jobs);
    release(&changing);
    return error;
}

void print_end(int session) {
    for (PrintJob *job = jobs; job < jobs + JOBS; job++) {
        if (job->state == COMING && job->session == session) {
            job->state = WAITING;
            wake(jobs);
        }
    }
}

int print_cancel(u32 number, const char *owner) {
    for (PrintJob *job = jobs; job < jobs + JOBS; job++) {
        if (job->state && job->number == number) {
            if (owner && !same(owner, job->owner)) {
                return DENIED;
            }
            job->cancelled = 1;
            wake(jobs);
            return OK;
        }
    }
    return NOT_FOUND;
}

/* The line for a job, or for number -1 how the printer is. Returns 0 when there is nothing. */
int print_describe(int number, char *to, u32 size) {
    if (number < 0) {
        const char *problem = trouble();
        return format(to, size, "Printer at LPT1: %s", problem ? problem : "ready");
    }
    PrintJob *job = &jobs[number];
    if (number >= JOBS || !job->state || job->cancelled) {
        return 0;
    }
    return format(to, size, "%5u  %-10s  %7u bytes  %s", job->number, job->owner, job->file.size,
            job->state == COMING ? "coming" : job->state == WAITING ? "waiting" : "printing");
}

static void output(PrintJob *job) {
    static u8 part[512];
    u32 at = 0, done = 0;
    const char *told = NULL;
    job->state = PRINTING;
    while (!down && !job->cancelled && !file_read(&volumes[0], &job->file, at, part, sizeof part, &done) && done) {
        for (u32 i = 0; i < done && !job->cancelled; ) {
            if (down) {
                return;                        /* it stays in the queue */
            }
            const char *problem = trouble();
            if (problem) {
                if (problem != told) {
                    append_log("Printer: %s", problem);
                }
                told = problem;
                sleep(TICKS_PER_SECOND);
            } else if (!(in8(PORT + 1) & 0x80)) {
                sleep(1);                      /* its buffer is full */
            } else {
                out8(PORT, part[i++]);
                out8(PORT + 2, 0x0D);
                out8(PORT + 2, 0x0C);
            }
        }
        at += done;
    }
    if (!down) {
        append_log("Print job %u of %s %s", job->number, job->owner, job->cancelled ? "cancelled" : "done");
        remove(job);
    }
}

static void print_run(void *unused) {
    (void) unused;
    for (;;) {
        PrintJob *next = NULL;
        int coming = 0;
        for (PrintJob *job = jobs; job < jobs + JOBS; job++) {
            if (job->state == COMING && ticks - job->touched > QUIET) {
                job->state = WAITING;
            }
            coming |= job->state == COMING;
            if (job->state == WAITING && (!next || job->number < next->number)) {
                next = job;
            }
        }
        if (next && !down) {
            take(&changing);
            release(&changing);
            output(next);
        } else {
            wait_for(jobs, coming ? TICKS_PER_SECOND : 0);
        }
    }
}

/* With volume SYS: what was left from the last time is printed first. */
void print_start(void) {
    Entry directory, e;
    u32 index = 0, n = 0;
    if (!file_find(&volumes[0], QUEUE, &directory)) {
        while (!file_list(&volumes[0], directory.cluster, &index, &e)) {
            u32 number = 0, i = 0;
            for (; e.name[i] >= '0' && e.name[i] <= '9'; i++) {
                number = number * 10 + e.name[i] - '0';
            }
            if (i == 8 && n < JOBS) {
                jobs[n] = (PrintJob) {.state = WAITING, .number = number, .file = e};
                copy(jobs[n++].owner, "-", NAME);
                last_number = number > last_number ? number : last_number;
            }
        }
    }
    process_start("Printer", print_run, NULL);
}
