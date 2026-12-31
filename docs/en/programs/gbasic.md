---
heading: "GBASIC"
description: "BASIC for the Simeiko console: a game without assembler."
floppies: [gamedev]
run: "gbasic caves"
guides: [gamedev]
programs: [game, tiles, tunes, try, basic]
---
`GBASIC CAVES` makes the cartridge `CAVES.NES` of the program `CAVES.BAS`. It takes pictures from `CAVES.TIL` and music from `CAVES.SNG`, if they exist. An XT is enough.

```
x = 100
DO
  WAIT
  IF PAD(1) AND RIGHT THEN x = x + 1
  IF PAD(1) AND LEFT THEN x = x - 1
  SPRITE 1, x, 100, 1
LOOP
```

| Word | What it does |
|---|---|
| `WAIT` | waits for the next frame, there are 60 in a second |
| `PAD(1)`, `HIT(1)` | what is pressed; what has just been pressed |
| `SPRITE n, x, y, p` | the moving thing `n` with the picture `p` |
| `TOUCH(1, 2)` | whether two things touch |
| `TILE c, r, p`, `TILE(c, r)` | puts a picture on the background; says which one is there |
| `PALETTE`, `PAINT`, `BACKGROUND` | colours |
| `SOUND n`, `MUSIC ON` | sounds and music |
| `RECORD n, x`, `RECORD(n)` | a record that the battery of the cartridge keeps |

The rest is as in our other [BASIC](basic.html): `IF`, `FOR`, `DO`, `GOSUB`, `DIM`, `DATA`, `PRINT`. `GBASIC.TXT` has all words.

- **Numbers** go from -32768 to 32767, and there are no text variables.
- **A mistake while it plays:** the console shows the line and the reason.
- **Speed:** enough for a snake, bricks or a maze. Write a fast platformer in [ASM65](asm65.html).
