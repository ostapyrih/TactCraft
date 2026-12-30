---
description: "Twisted pair: from a computer to a hub, up to 100 blocks."
guides: [network]
with: [network_hub, card_ne2000]
---
{% include chain.html c="pc_case_at|network_utp_cable:100|network_hub" %}

- Click the {% include i.html id="card_ne2000" %}, then a socket of the {% include i.html id="network_hub" text="hub" %} or a {% include i.html id="network_switch" text="switch" %}.
- It does **not** join two computers directly, only through a hub or a switch.
- When one cable breaks, the rest of the network goes on.
