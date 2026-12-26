---
description: "The heart of a mobile network: connects the calls of telephones. A network needs one."
guides: [mobile]
with: [hlr_rack, bts_cabinet, trunk_cable, serial_cable, floppy_360k_operator, battery_cabinet]
---
{% include chain.html c="pc_case_xt|serial_cable:12|msc_rack|trunk_cable:64|bts_cabinet" %}

1. Plug it in.
2. A COM cable to the computer, port **COM1**.
3. Join it to the {% include i.html id="hlr_rack" text="register" %} and every {% include i.html id="bts_cabinet" text="tower cabinet" %} with {% include i.html id="trunk_cable" text="trunk cable" %}.
4. Run `MSC` from the {% include i.html id="floppy_360k_operator" %} on the computer.

- Up to **16 calls** at once. The network works only while `MSC` runs.
- Click it with an empty hand: it tells what is missing.
- Joined to a {% include i.html id="phone_exchange" text="telephone exchange" %}, it calls ordinary telephones too.
