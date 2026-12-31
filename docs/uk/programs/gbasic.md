---
heading: "GBASIC"
description: "BASIC для приставки «Сімейко»: гра без асемблера."
floppies: [gamedev]
run: "gbasic caves"
guides: [gamedev]
programs: [game, tiles, tunes, try, basic]
---
`GBASIC CAVES` робить картридж `CAVES.NES` із програми `CAVES.BAS`. Картинки бере з `CAVES.TIL`, музику з `CAVES.SNG`, якщо вони є. Працює від XT.

```
x = 100
DO
  WAIT
  IF PAD(1) AND RIGHT THEN x = x + 1
  IF PAD(1) AND LEFT THEN x = x - 1
  SPRITE 1, x, 100, 1
LOOP
```

| Слово | Що робить |
|---|---|
| `WAIT` | чекає наступного кадру, їх 60 за секунду |
| `PAD(1)`, `HIT(1)` | що натиснуто; що натиснули щойно |
| `SPRITE n, x, y, p` | рухома річ `n` з картинкою `p` |
| `TOUCH(1, 2)` | чи торкаються дві речі |
| `TILE c, r, p`, `TILE(c, r)` | ставить картинку на тлі; каже, яка там є |
| `PALETTE`, `PAINT`, `BACKGROUND` | кольори |
| `SOUND n`, `MUSIC ON` | звуки й музика |
| `RECORD n, x`, `RECORD(n)` | рекорд, який тримає батарейка картриджа |

Решта як у звичайному [BASIC](basic.html): `IF`, `FOR`, `DO`, `GOSUB`, `DIM`, `DATA`, `PRINT`. Усі слова описує `GBASIC.TXT`.

- **Числа** від -32768 до 32767, текстових змінних немає.
- **Помилка під час гри:** приставка пише на екрані рядок і причину.
- **Швидкість:** для змійки, цеглинок чи лабіринту вистачить, швидкий платформер краще писати в [ASM65](asm65.html).
