---
description: "The telephone modem and your own BBS in TactCraft."
---
With a modem a computer calls another computer. First you need a working [telephone exchange](telephones.html) with `PBX`.

{% include chain.html c="pc_case_xt|serial_cable:12|phone_modem|phone_cable:64|phone_exchange" %}

1. Place a {% include i.html id="phone_modem" %} and, with VoltCraft, plug it in through an [adapter for 12 V](power.html#small-devices-and-adapters).
2. A COM cable to the computer, a telephone cable to the exchange.
3. The same at the other end.

## Calling

Buy the {% include i.html id="floppy_360k_comm" %} from a programmer of Hayloft and start `COMM`.

| Keys | What they do |
|---|---|
| <kbd>Alt</kbd> + <kbd>D</kbd> | dial a number or a name from the book |
| <kbd>Alt</kbd> + <kbd>A</kbd> | add to the telephone book |
| <kbd>Alt</kbd> + <kbd>S</kbd> | send a file |
| <kbd>Alt</kbd> + <kbd>R</kbd> | receive a file; it asks where to put it |
| <kbd>Alt</kbd> + <kbd>H</kbd> | hang up |
| <kbd>Alt</kbd> + <kbd>X</kbd> | leave |

**To answer** a call, start `COMM` on the other computer too, and type `ATA` when it says `RING`.

## Your own BBS

A BBS answers by itself. Callers sign up, leave messages and exchange files.

1. Buy the {% include i.html id="floppy_360k_bbs" %}. Install it on the disk and start it:
   ```
   a:
   install
   c:
   bbs
   ```
2. Write your greeting into `C:\FREEDOS\BBS.TXT` and put files for callers into the directory `C:\FREEDOS\FILES`.
3. Give your number to your friends. <kbd>L</kbd> lets you in at the computer itself, <kbd>Esc</kbd> stops the BBS.

**Several callers at once.** One modem is one caller. Add a {% include i.html id="card_multi_serial" %}, connect more modems to it, each with a line of its own from the exchange, and start the BBS with the numbers of the ports: `bbs 1 5 6 7`. All callers see the same messages and files.

**Without a computer.** A {% include i.html id="serial_terminal" text="terminal" %} can call a BBS, too: connect it to a modem with a COM cable and type `ATDT` and the number.
