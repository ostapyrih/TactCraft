---
description: "A telephone exchange: connects up to 24 telephones. A program on a computer runs it."
guides: [telephones, connections]
with: [serial_cable, phone_cable, floppy_360k_pbx, exchange_battery, phone_cable_multi, trunk_cable]
---
{% include chain.html c="pc_case_xt|serial_cable:12|phone_exchange|phone_cable:64|phone_rotary" %}

1. Plug it in and join it to a computer with a COM cable.
2. Click a telephone with a {% include i.html id="phone_cable" text="telephone cable" %}, then a socket at the front. The number of the socket is the number of the line.
3. Run `PBX` from the {% include i.html id="floppy_360k_pbx" %} on the computer.

- The first line has the number 101, the last 124.
- **Without the program** the handsets are silent.
- The exchange feeds the telephones. When the power fails, an {% include i.html id="exchange_battery" %} keeps it going.
- A {% include i.html id="trunk_cable" %} joins two exchanges to 48 lines.
