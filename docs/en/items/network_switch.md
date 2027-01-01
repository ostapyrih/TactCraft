---
description: "A switch: like a hub, but every computer has its own 10 Mbit instead of sharing them."
guides: [network]
with: [network_utp_cable, card_ne2000, network_hub, server_tower]
---
{% include chain.html c="pc_case_at|network_utp_cable:100|network_switch|network_utp_cable:100|server_tower" %}

1. With VoltCraft, plug it in through an [adapter for 21 V](../power.html#small-devices-and-adapters).
2. Click the card of the computer and then one of the eight sockets with {% include i.html id="network_utp_cable" text="twisted pair" %}.
3. Click a socket with an empty hand to see how much went through it.

- **When you need it:** a big network through several houses, or a spare cable. It does not make one computer faster, and for a house a {% include i.html id="network_hub" text="hub" %} is enough.
- Data go only where they belong.
- Hubs can be connected to it: the rule of at most four in a row starts anew at a switch.
- Two ways between switches are allowed: the second waits as a spare until the first one breaks.
- It also has a port for coax.
