---
heading: "CARDDRV"
description: "The driver of the card reader: a memory card becomes a drive of a desktop computer."
floppies: [drives]
run: "install card"
with: [card_memory_reader, memory_card_512k, memory_card_1mb]
guides: [palmtop]
programs: [drvlink]
---
1. Put a card reader into the case.
2. Insert the floppy and type `a:`, then `install card`. Once is enough.
3. Restart the computer. While it starts, it tells the letter of the card, usually `D:`.

You do not start `CARDDRV` yourself: it loads with DOS. A palmtop does not need it, there the card is `A:` right away. Cards need no formatting.
