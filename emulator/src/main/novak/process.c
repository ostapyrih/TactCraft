#include "kernel.h"

#define STACK 8192
#define PIC1 0x20
#define PIC2 0xA0

void switch_stack(u32 *save, u32 load);
void idle(void);
void start_process(void);

typedef struct { u32 edi, esi, ebp, esp, ebx, edx, ecx, eax, vector, code, eip, cs, flags; } Frame;

volatile u32 ticks;
Process processes[PROCESSES];
static u8 stacks[PROCESSES][STACK] __attribute__((aligned(16)));
static Process *running = &processes[0];
static void (*handlers[16])(void);
static u32 idle_time, idle_since, counted_from;

static u32 disable(void) {
    u32 flags;
    __asm__ volatile("pushfl; popl %0; cli" : "=r"(flags) : : "memory");
    return flags;
}

static void restore(u32 flags) { __asm__ volatile("pushl %0; popfl" : : "r"(flags) : "memory", "cc"); }

/* Clocks of the timer, 1193182 a second. Interrupts must be off. */
static u32 clocks(void) {
    out8(0x43, 0);
    u32 low = in8(0x40);
    return (ticks << 16) + 0xFFFF - (low | in8(0x40) << 8);
}

void on_interrupt(Frame *frame) {
    if (frame->vector < 32) {
        show(CONSOLE);
        print_colour(RED, "\nAbend: processor fault %u, code %x, in process %s at %x\n", frame->vector, frame->code, running->name, frame->eip);
        print("System halted. Restart the computer.\n");
        stop();
    }
    int irq = frame->vector - 32;
    if (irq == 0) {
        ticks++;
        for (Process *p = processes; p < processes + PROCESSES; p++) {
            if (p->used && !p->ready && p->until && (int) (ticks - p->until) >= 0) {
                p->ready = 1;
            }
        }
    } else if (handlers[irq]) {
        handlers[irq]();
    }
    if (irq >= 8) {
        out8(PIC2, 0x20);
    }
    out8(PIC1, 0x20);
}

void listen(int irq, void (*handler)(void)) {
    handlers[irq] = handler;
    u16 port = irq < 8 ? PIC1 + 1 : PIC2 + 1;
    out8(port, in8(port) & ~(1 << (irq & 7)));
}

/* Goes on with the next process that has something to do. Interrupts are off. */
static void schedule(void) {
    Process *before = running, *p = running;
    for (;;) {
        for (int i = 0; i < PROCESSES; i++) {
            if (++p == processes + PROCESSES) {
                p = processes;
            }
            if (p->used && p->ready) {
                if (p != before) {
                    running = p;
                    switch_stack(&before->stack, p->stack);
                }
                return;
            }
        }
        idle_since = clocks();
        idle();
        idle_time += clocks() - idle_since;
    }
}

void yield(void) {
    u32 flags = disable();
    schedule();
    restore(flags);
}

int wait_for(const void *event, u32 most) {
    u32 flags = disable();
    running->waits_for = event;
    running->until = most ? (ticks + most) | !(ticks + most) : 0;
    running->ready = 0;
    schedule();
    int happened = running->waits_for == NULL;
    running->waits_for = NULL;
    restore(flags);
    return happened;
}

void sleep(u32 count) {
    static const u8 nothing;
    wait_for(&nothing, count ? count : 1);
}

void wake(const void *event) {
    u32 flags = disable();
    for (Process *p = processes; p < processes + PROCESSES; p++) {
        if (p->used && !p->ready && p->waits_for == event) {
            p->ready = 1;
            p->waits_for = NULL;
        }
    }
    restore(flags);
}

void take(Lock *lock) {
    while (lock->taken) {
        wait_for(lock, 0);
    }
    lock->taken = 1;
}

void release(Lock *lock) {
    lock->taken = 0;
    wake(lock);
}

void process_start(const char *name, void (*run)(void *), void *argument) {
    for (int i = 1; i < PROCESSES; i++) {
        Process *p = &processes[i];
        if (!p->used) {
            u32 *stack = (u32 *) (stacks[i] + STACK) - 5;
            stack[0] = 0;                       /* EDI, ESI, EBX, EBP, then where to go */
            stack[1] = (u32) argument;
            stack[2] = (u32) run;
            stack[3] = 0;
            stack[4] = (u32) start_process;
            p->stack = (u32) stack;
            p->name = name;
            p->waits_for = NULL;
            p->until = 0;
            p->ready = p->used = 1;
            return;
        }
    }
    print_colour(RED, "Too many processes, %s was not started\n", name);
}

void process_ended(void) {
    disable();
    running->used = running->ready = 0;
    schedule();
}

u32 busy_percent(void) {
    u32 flags = disable();
    u32 time = clocks(), all = (time - counted_from) >> 8, idle = idle_time >> 8;
    counted_from = time;
    idle_time = 0;
    restore(flags);
    return all == 0 || idle >= all ? 0 : 100 - idle * 100 / all;
}

static void processes_start(void) {
    static const u8 commands[][2] = {{PIC1, 0x11}, {PIC2, 0x11}, {PIC1 + 1, 32}, {PIC2 + 1, 40}, {PIC1 + 1, 4}, {PIC2 + 1, 2},
            {PIC1 + 1, 1}, {PIC2 + 1, 1}, {PIC1 + 1, 0xFA}, {PIC2 + 1, 0xFF}, {0x43, 0x34}, {0x40, 0}, {0x40, 0}};
    for (u32 i = 0; i < COUNT(commands); i++) {
        out8(commands[i][0], commands[i][1]);
    }
    running->used = running->ready = 1;
    running->name = "Idle";
}

void main(void) {
    processes_start();
    screen_start();
    keyboard_start();
    __asm__ volatile("sti");
    disk_start();
    process_start("Console", console_run, NULL);
    process_start("Monitor", monitor_run, NULL);
    for (;;) {
        static const u8 never;
        wait_for(&never, 0);
    }
}
