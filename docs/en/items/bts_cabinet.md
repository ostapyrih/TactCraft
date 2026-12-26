---
description: "The cabinet of a tower: gives mobile telephones coverage around it."
guides: [mobile]
with: [bts_carrier_module, cell_antenna_omni, cell_antenna_sector, coax_cable, trunk_cable, msc_rack, battery_cabinet]
---
{% include chain.html c="msc_rack|trunk_cable:64|bts_cabinet|coax_cable:32|cell_antenna_omni" %}

1. Plug it into a **three-phase** VoltCraft socket.
2. Click it with at least one {% include i.html id="bts_carrier_module" text="carrier module" %}.
3. Join an antenna on a mast with an {% include i.html id="coax_cable" text="antenna cable" %}, up to three for a cabinet.
4. Join it to the {% include i.html id="msc_rack" text="switching centre" %} with trunk cable.

- Click it with an empty hand: it tells what is missing. A click on the door also opens or closes it.
- It serves **either** GSM **or** 1G. Change it over COM: `MODE 1G`.
- Give neighbouring towers different carriers with `CHAN`.
