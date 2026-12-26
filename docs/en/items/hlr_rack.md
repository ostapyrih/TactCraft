---
description: "The register of subscribers: gives numbers to mobile telephones and remembers who is in the network."
guides: [mobile]
with: [msc_rack, sim_card, trunk_cable, serial_cable, floppy_360k_operator]
---
{% include chain.html c="msc_rack|trunk_cable:64|hlr_rack" %}

1. Plug it in and join it to the {% include i.html id="msc_rack" text="switching centre" %} with trunk cable.
2. Click it with a {% include i.html id="sim_card" text="SIM card" %}, a 1G telephone or a pager: they get a number.

- It keeps messages for those who are out of reach.
- The program `HLR` on a computer changes numbers, bars subscribers and names the network.
