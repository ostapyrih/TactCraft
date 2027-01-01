---
description: "A hub: joins up to six computers in a network, each with its own cable."
guides: [network]
with: [network_utp_cable, card_ne2000, network_coax_cable]
---
{% include chain.html c="pc_case_at|network_utp_cable:100|network_hub|network_utp_cable:100|pc_case_tower" %}

1. With VoltCraft, plug it in through an [adapter for 12 V](../power.html#small-devices-and-adapters).
2. Click the card of the computer and then a socket of the hub with {% include i.html id="network_utp_cable" text="twisted pair" %}.
3. Click the hub with an empty hand to see how many sockets are in use.

- It also has a port for coax, so an old network joins a new one.
- Hubs can be joined, up to **four** in a row and without rings.
- All share 10 Mbit, enough for dozens of computers. For a big network there is a {% include i.html id="network_switch" text="switch" %}.
