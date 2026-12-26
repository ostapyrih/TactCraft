---
heading: "NET"
description: "Starts the network and gives the computer a number. No network program works without it."
floppies: [net]
run: "net 5"
with: [card_ne1000, card_ne2000, card_wavelan]
guides: [network]
programs: [ping, share, ftp, chat, workgrp]
---
1. Install the floppy: `a:`, `install`, `c:`.
2. `net 5` makes this computer number 5 with the address `192.168.1.5`. **Each one needs its own number** from 1 to 254.
3. From then on `net` is enough, it remembers the number.

- To start the network with the computer, add `CALL NET` to `C:\FDAUTO.BAT`.
- It finds the card by itself: NE1000, NE2000 or WaveLAN. If there is none, it says so.
- It does not know whether a cable is connected: try `ping`.
