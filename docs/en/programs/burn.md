---
heading: "BURN"
description: "Writes a game on as many chips as you like, and reads them back."
floppies: [gamedev]
run: "burn mygame 16"
with: [mcu_programmer, eprom_blank, parallel_cable]
guides: [gamedev]
programs: [asm65, try, repo]
---
| Command | What it does |
|---|---|
| `burn mygame` | one chip with `MYGAME.NES` |
| `burn mygame 16` | sixteen in a row, up to 255 |
| `burn /r mygame` | reads a written chip into a new file `MYGAME.NES` |
| `burn /s` | stops writing |

While it writes you see `Written: 3 of 16`. Any key goes back to DOS, and the programmer goes on alone, even when the PC is off.
