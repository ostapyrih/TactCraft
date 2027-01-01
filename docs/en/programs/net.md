---
heading: "NET"
description: "Starts the network and gives the computer a number. No network program works without it."
floppies: [net]
run: "net 5"
with: [card_ne1000, card_ne2000, card_wavelan, radio_modem]
guides: [network]
programs: [route, ping, share, ftp, chat, workgrp]
---
1. Install the floppy: `a:`, `install`, `c:`.
2. `net 5` makes this computer number 5 with the address `192.168.1.5`. **Each one needs its own number** from 1 to 254.
3. From then on `net` is enough, it remembers the number.

| Command | What it does |
|---|---|
| `NET 5` | number 5 in network 1 |
| `NET 2.5` | number 5 in network 2, when there are several |
| `NET AUTO` | takes a free number from [a Novak server](../novak.html#names-and-addresses) |
| `NET 5 DNS 10` | also asks computer 10 for names |
| `NET 2.5 GATE 9` | the router here is number 9, not 1 |
| `NET TEST`, `NET TEST 7` | looks [where the network is broken](../network.html#not-working-net-test) |
| `NET ?` | help |
| `NETCOM 1 7` | the network through COM1, when the access point runs `GATE 1 7` |
| `NETCOM STOP` | gives the COM port back |

- To start the network with the computer, add `CALL NET` to `C:\FDAUTO.BAT`.
- It finds the card by itself: NE1000, NE2000 or WaveLAN. Without one it looks for a [radio modem at a COM port](../network.html#a-computer-without-a-card-by-radio-modem).
- It does not know whether a cable is connected: try `net test`.
