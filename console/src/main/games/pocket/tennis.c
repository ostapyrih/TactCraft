/* Two bats and a ball: against the console, or with a cable against another player. */
#include "kit.h"
#include "tennis.h"

#define TOP 16
#define BOTTOM 144
#define BAT 24
#define GOAL 7

static u8 players, level, points[2], bat[2], serving, count;
/** In sixteenths of a dot. */
static i16 x, y, speed_x, speed_y;

static void draw(void) {
    u8 i, j;
    struct sprite *s = SPRITES;
    for (i = 0; i < 2; i++) {
        for (j = 0; j < 3; j++, s++) {
            s->y = bat[i] + j * 8 + 16;
            s->x = i ? 160 : 8;
            s->tile = i ? T_RIGHT : T_LEFT;
            s->flags = i;
        }
    }
    s->y = (u8) (y >> 4) + 16;
    s->x = (u8) (x >> 4) + 8;
    s->tile = T_BALL;
    s->flags = 2;
}

static void scores(void) {
    number(7, 0, points[0], 1);
    number(12, 0, points[1], 1);
}

static void serve(void) {
    x = serving ? 144 * 16 : 8 * 16;
    y = (bat[serving] + 8) * 16;
    speed_x = serving ? -24 : 24;
    speed_y = (i16) random(25) - 12;
    count = 50;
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

static void steer(u8 i, u8 keys, u8 fast) {
    if (keys & UP && bat[i] >= TOP + fast) {
        bat[i] -= fast;
    }
    if (keys & DOWN && bat[i] <= BOTTOM - BAT - fast) {
        bat[i] += fast;
    }
}

/** What the console does: it looks at the ball only when it comes, and the easy one is slow. */
static u8 think(void) {
    u8 aim = (u8) (y >> 4) + 4, middle = bat[1] + BAT / 2;
    if (speed_x < 0 || x < (level ? 40 : 80) * 16) {
        aim = 80;
    }
    if (!level && frames & 1) {
        return 0;
    }
    return aim + 5 < middle ? UP : aim > middle + 5 ? DOWN : 0;
}

static void hits_bat(u8 i) {
    i16 off = (y >> 4) + 4 - (bat[i] + BAT / 2);
    if (off < -15 || off > 15) {
        return;
    }
    if (speed_x < 56 && speed_x > -56) {
        speed_x += speed_x < 0 ? -2 : 2;
    }
    speed_x = -speed_x;
    speed_y = off * 2 + (speed_y >> 1);
    x = i ? 144 * 16 : 8 * 16;
    sound(KNOCK);
}

static u8 play(void) {
    u8 i;
    screen_off();
    clear();
    for (i = 0; i < 20; i++) {
        put(i, 1, T_EDGE);
    }
    for (i = 2; i < 18; i++) {
        put(9, i, T_NET);
    }
    if (players == 2) {
        print(me ? 14 : 0, 0, "  YOU");
    } else {
        print(0, 0, " YOU");
    }
    points[0] = points[1] = 0;
    bat[0] = bat[1] = 68;
    serving = 0;
    scores();
    serve();
    draw();
    screen_on();
    while (1) {
        if (!look()) {
            return 0;
        }
        steer(0, pads[0], 2);
        steer(1, players == 2 ? pads[1] : think(), players == 2 || level ? 2 : 1);
        if (count) {
            count--;
            y = (bat[serving] + 8) * 16;
        } else {
            x += speed_x;
            y += speed_y;
            if (y < TOP * 16) {
                y = TOP * 16;
                speed_y = -speed_y;
                sound(TICK);
            } else if (y > (BOTTOM - 8) * 16) {
                y = (BOTTOM - 8) * 16;
                speed_y = -speed_y;
                sound(TICK);
            }
            if (speed_x < 0 && x <= 8 * 16 && x > 0) {
                hits_bat(0);
            } else if (speed_x > 0 && x >= 144 * 16 && x < 152 * 16) {
                hits_bat(1);
            }
            if (x < 0 || x > 152 * 16) {
                i = x < 0;
                points[i]++;
                sound(CRASH);
                scores();
                serving = !i;
                if (points[i] == GOAL) {
                    x = 72 * 16;
                    SPRITES[6].y = 0;
                    sound(WIN);
                    print(5, 9, i == (players == 2 ? me : 0) ? " YOU WIN! " : " YOU LOSE ");
                    for (i = 0; i < 120; i++) {
                        if (!look()) {
                            return 0;
                        }
                    }
                    return 1;
                }
                serve();
            }
        }
        draw();
    }
}

void main(void) {
    u8 choice;
    setup(tiles, sizeof(tiles) >> 4);
    while (1) {
        choice = menu("T E N N I S", "EASY|HARD|2 PLAYERS");
        players = choice == 2 ? 2 : 1;
        level = choice;
        if (players == 2 && !connect()) {
            continue;
        }
        if (!play()) {
            lost();
        }
    }
}
