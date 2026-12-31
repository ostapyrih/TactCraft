---
description: "Four COM ports on one card: several modems for a BBS, or terminals."
guides: [modem, connections]
with: [serial_rj45_cable, serial_cable, phone_modem, serial_terminal]
---
{% include chain.html c="pc_case_xt|serial_cable:12|phone_modem|phone_cable:64|phone_exchange" %}

1. Put the card into a free slot of any computer from an XT on.
2. Every RJ-45 socket needs an {% include i.html id="serial_rj45_cable" text="adapter" %}: click the card at the back with it.
3. Then a usual {% include i.html id="serial_cable" text="COM cable" %} goes to the modem or terminal.

- The first card has **COM5–COM8**, a second one **COM9–COM12**.
- DOS and the BIOS do not know these ports. {% include p.html id="bbs" %} does: `bbs 5 6 7 8` answers four calls at once.
- `COMM`, `XFER` and `REMOTE` only work with COM1–COM4.
