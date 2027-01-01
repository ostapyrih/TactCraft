---
heading: "LABEL"
description: "Prints a picture on stickers for cartridges."
floppies: [gamedev]
run: "label game.bmp 16"
with: [printer_dot_matrix, label_blank, printer_ribbon_color]
guides: [printer, gamedev]
programs: [paint, game, burn]
---
| Command | What it does |
|---|---|
| `label game.bmp` | one sticker |
| `label game.bmp 16` | sixteen in a row, 99 at most |
| `label game.bmp 16 "My game"` | with a name on each |
| `label game.bmp /b` | in black only, for the ordinary ribbon |

Draw the `.BMP` picture in [PAINT](paint.html). `LABEL` cuts white borders off and shrinks the rest to 32 × 32 dots, so draw large and simple.
