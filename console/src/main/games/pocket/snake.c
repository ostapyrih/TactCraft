/* A snake for one, or two snakes with a cable. */
#include "kit.h"
#include "snake.h"

#define WIDTH 20
#define HEIGHT 18
#define EMPTY 0
#define WALL 9
#define APPLE 10

static const i8 dx[] = {1, -1, 0, 0}, dy[] = {0, 0, -1, 1};

/** What is where. A piece of a snake remembers in which direction the next one lies, plus 1. */
static u8 field[HEIGHT][WIDTH];

struct snake {
    u8 x, y, tail_x, tail_y, way, next, grow, dead, wins;
    u16 score;
};
static struct snake snakes[2];
static u8 players;
static u16 best;

static void apple(void) {
    u8 x, y;
    do {
        x = 1 + random(WIDTH - 2);
        y = 2 + random(HEIGHT - 3);
    } while (field[y][x]);
    field[y][x] = APPLE;
    put(x, y, T_APPLE);
}

static void scores(void) {
    if (players == 1) {
        number(6, 0, snakes[0].score, 4);
        number(15, 0, best, 4);
    } else {
        number(6, 0, snakes[0].wins, 1);
        number(18, 0, snakes[1].wins, 1);
    }
}

static void begin(void) {
    u8 x, y, i;
    struct snake *s;
    screen_off();
    clear();
    for (y = 1; y < HEIGHT; y++) {
        for (x = 0; x < WIDTH; x++) {
            i = y == 1 || y == HEIGHT - 1 || x == 0 || x == WIDTH - 1;
            field[y][x] = i ? WALL : EMPTY;
            if (i) {
                put(x, y, T_WALL);
            }
        }
    }
    for (i = 0; i < players; i++) {
        s = snakes + i;
        s->way = s->next = i;
        s->x = s->tail_x = i ? 15 : 4;
        s->y = s->tail_y = i ? 12 : 6;
        s->grow = 3;
        s->dead = 0;
        s->score = 0;
        field[s->y][s->x] = i + 1;
        put(s->x, s->y, T_HEAD + i * 6 + i);
    }
    if (players == 1) {
        print(0, 0, "SCORE");
        print(11, 0, "TOP");
    } else {
        print(0, 0, "FIRST");
        print(11, 0, "SECOND");
        put(me ? 19 : 7, 0, '<');
    }
    scores();
    apple();
    screen_on();
}

static void steer(struct snake *s, u8 pressed) {
    u8 way = pressed & RIGHT ? 0 : pressed & LEFT ? 1 : pressed & UP ? 2 : pressed & DOWN ? 3 : s->next;
    if ((way ^ 1) != s->way) {
        s->next = way;
    }
}

static void move(u8 i) {
    struct snake *s = snakes + i;
    u8 x, y, way, there, body = i ? T_BODY + 6 : T_BODY;
    s->way = s->next;
    x = s->x + dx[s->way];
    y = s->y + dy[s->way];
    if (!s->grow) {
        /* The tail goes first, so one may follow it closely */
        way = field[s->tail_y][s->tail_x] - 1;
        field[s->tail_y][s->tail_x] = EMPTY;
        put(s->tail_x, s->tail_y, ' ');
        s->tail_x += dx[way];
        s->tail_y += dy[way];
    } else {
        s->grow--;
    }
    there = field[y][x];
    field[s->y][s->x] = s->way + 1;
    put(s->x, s->y, body);
    if (there != EMPTY && there != APPLE) {
        s->dead = 1;
        put(s->x, s->y, T_CRASH);
        return;
    }
    s->x = x;
    s->y = y;
    field[y][x] = s->way + 1;
    put(x, y, (i ? T_HEAD + 6 : T_HEAD) + s->way);
    if (there == APPLE) {
        s->grow += 2;
        s->score += 10;
        if (s->score > best) {
            best = s->score;
        }
        sound(EAT);
        scores();
        apple();
    }
}

static u8 look(void) {
    if (players == 1) {
        wait();
        pads[0] = pad;
        hits[0] = hit;
        return 1;
    }
    return wait_both();
}

/** Until somebody hits something. Returns 0 when the cable is gone. */
static u8 round(void) {
    u8 i, speed, count = 0;
    u16 eaten;
    begin();
    while (1) {
        if (!look()) {
            return 0;
        }
        for (i = 0; i < players; i++) {
            steer(snakes + i, hits[i]);
        }
        eaten = snakes[0].score + (players == 2 ? snakes[1].score : 0);
        speed = eaten >= 300 ? 4 : 10 - (u8) (eaten / 50);
        if (++count < speed) {
            continue;
        }
        count = 0;
        for (i = 0; i < players; i++) {
            move(i);
        }
        if (snakes[0].dead || players == 2 && snakes[1].dead) {
            sound(CRASH);
            return 1;
        }
    }
}

static u8 ask(const char *text) {
    u8 i;
    for (i = 0; i < 40; i++) {
        if (!look()) {
            return 0;
        }
    }
    print(4, 9, text);
    do {
        if (!look()) {
            return 0;
        }
    } while (!((hits[0] | (players == 2 ? hits[1] : 0)) & A) && !(players == 1 && hit & START));
    return 1;
}

void main(void) {
    u8 fine;
    setup(tiles, sizeof(tiles) >> 4);
    if (((u8 *) 0xA000)[0] == 'S' && ((u8 *) 0xA000)[1] == 'N') {
        best = *(u16 *) 0xA002;
    }
    while (1) {
        players = menu("S N A K E", "1 PLAYER|2 PLAYERS") + 1;
        if (players == 1) {
            do {
                snakes[0].wins = 0;
                round();
                ((u8 *) 0xA000)[0] = 'S';
                ((u8 *) 0xA000)[1] = 'N';
                *(u16 *) 0xA002 = best;
                ask(" GAME OVER ");
            } while (!(pad & B) && !(hit & START));
            continue;
        }
        if (!connect()) {
            continue;
        }
        snakes[0].wins = snakes[1].wins = 0;
        do {
            fine = round();
            if (fine) {
                if (snakes[0].dead != snakes[1].dead) {
                    snakes[snakes[0].dead].wins++;
                }
                scores();
                if (snakes[0].wins == 5 || snakes[1].wins == 5) {
                    sound(WIN);
                    fine = ask((snakes[me].wins == 5) ? "  YOU WIN  " : " YOU LOSE  ");
                    break;
                }
                fine = ask(snakes[0].dead & snakes[1].dead ? "   DRAW    " : snakes[0].dead ? "  2nd WINS " : "  1st WINS ");
            }
        } while (fine);
        if (!fine) {
            lost();
        }
    }
}
