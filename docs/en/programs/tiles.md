---
heading: "TILES"
description: "Draws pictures for games of the console."
floppies: [gamedev]
run: "tiles my"
guides: [gamedev]
programs: [game, gbasic, asm65, tunes]
---
`TILES MY` opens `MY.TIL`. If there is no such file, you begin with ready ones: a ball, a man, a ghost, a star, a wall, a coin.

It needs a CGA, EGA or VGA card. A mouse helps, but the keys are enough.

| Key | What it does |
|---|---|
| Arrows, `0`-`3` | choose a dot and give it a colour, `0` is nothing |
| Space | the same colour again |
| PgUp, PgDn | the picture beside it |
| Tab | the page of the background or that of moving things |
| `X`, `Y`, `R` | mirror, upside down, turn |
| `C`, `V`, `U` | copy, paste, undo |
| `N` | a name, so that you remember |
| F2, Esc | save, exit |

**Mouse:** the left button draws, the right one erases, a click on a small picture chooses it.

**The colours** are only stand-ins here. The game sets the real ones with `PALETTE`.
