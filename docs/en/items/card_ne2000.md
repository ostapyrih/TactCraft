---
description: "The network card of a 286 and 386: works through a hub and with the old coax."
guides: [network, newer-computers]
with: [network_hub, network_utp_cable, bnc_tee, floppy_360k_net]
---
{% include chain.html c="pc_case_at|network_utp_cable:100|network_hub|network_utp_cable:100|pc_case_tower" %}

- Has **two sockets**: for {% include i.html id="network_utp_cable" text="twisted pair" %} and for {% include i.html id="network_coax_cable" text="coax" %}.
- A {% include i.html id="network_hub" text="hub" %} is the easiest: you need no T-connectors and no terminators.
- The programs are the same, from the {% include i.html id="floppy_360k_net" %}. Takes 4 W.
