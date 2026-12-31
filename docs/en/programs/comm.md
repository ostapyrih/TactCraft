---
heading: "COMM and VCOMM"
description: "Calls another computer or a BBS by modem. It has a telephone book and sends files."
floppies: [comm]
run: "comm"
with: [phone_modem, phone_charger, phone_data_cable, serial_cable]
guides: [modem, palmtop]
programs: [bbs, xfer, term]
---
{% include chain.html c="pc_case_xt|serial_cable:12|phone_modem|phone_cable:64|phone_exchange" %}

| Keys | What they do |
|---|---|
| <kbd>Alt</kbd>+<kbd>D</kbd> | dial a number or a name from the book |
| <kbd>Alt</kbd>+<kbd>A</kbd> | add to the book |
| <kbd>Alt</kbd>+<kbd>S</kbd>, <kbd>Alt</kbd>+<kbd>R</kbd> | send a file, receive a file |
| <kbd>Alt</kbd>+<kbd>H</kbd> | hang up |
| <kbd>F1</kbd>, <kbd>Alt</kbd>+<kbd>X</kbd> | help, exit |

- **To answer a call,** type `ATA` when you see `RING`.
- **A modem at COM2:** `comm 2`.
- **`VCOMM`** is the same in a window of Vikna, with the same book.
- {% include p.html id="remote" %} for a {% include i.html id="serial_terminal" text="terminal" %} is on the same floppy.
- It also works with a mobile telephone in its charger.
