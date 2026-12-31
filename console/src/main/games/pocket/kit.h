/* What the games for the pocket console share. */
#include <stdint.h>
typedef uint8_t u8;
typedef int8_t i8;
typedef uint16_t u16;
typedef int16_t i16;

#define REG(at) (*(volatile u8 *) (0xFF00 + (at)))
#define RIGHT 1
#define LEFT 2
#define UP 4
#define DOWN 8
#define A 16
#define B 32
#define SELECT 64
#define START 128

/** Which buttons are down, and which have just been pressed. */
extern u8 pad, hit;
extern volatile u8 frames, shown, queued, linked;
/** With a cable: which of the two this console is, and the buttons of both. */
extern u8 me, pads[2], hits[2];

struct sprite { u8 y, x, tile, flags; };
#define SPRITES ((struct sprite *) 0xC000)

/** Of each tile of the game, and 16 palettes: the console without colours ignores them. Made from the .til file. */
extern const u8 paints[], colours[];
/** The palette for letters. */
extern u8 ink;

void setup(const u8 *tiles, u8 count);
/** Waits for the next picture and reads the buttons. */
void wait(void);
void pause(u8 count);
/** To draw a lot at once. */
void screen_off(void);
void screen_on(void);
void clear(void);
/** With the screen off or on; with it on, at most 16 in a picture, then it waits. */
void put(u8 x, u8 y, u8 tile);
void print(u8 x, u8 y, const char *text);
void number(u8 x, u8 y, u16 value, u8 digits);
u8 random(u8 below);
void seed(u8 value);

#define TICK 0
#define EAT 1
#define CRASH 2
#define WIN 3
#define KNOCK 4
void sound(u8 which);

/** Returns which of the lines, with | between them, was chosen. */
u8 menu(const char *title, const char *lines);
/** Waits for the other console. Returns 0 when the player does not want to any more. */
u8 connect(void);
/** Like wait(), and exchanges the buttons. Returns 0 when the cable is gone. */
u8 wait_both(void);
void lost(void);
