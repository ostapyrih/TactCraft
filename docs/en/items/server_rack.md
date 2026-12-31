---
description: "A cabinet for four servers: inside they are connected already, outside there are one cord and one cable."
guides: [novak, network, power]
with: [server_tower, network_switch, network_hub, kvm_switch, card_ne2000]
---
{% include chain.html c="server_rack|network_utp_cable:100|network_hub|network_utp_cable:100|pc_case_xt" %}

1. Place the rack: it is **two blocks high**. Plug in one earthed cord.
2. Build a {% include i.html id="server_tower" %} as usual, with {% include i.html id="card_ne2000" %}. **Switch it off** and take it as a whole: {% include i.html id="screwdriver" %} and **Shift + right-click**.
3. Click a free shelf with the tower. There are four.
4. On the shelf above the servers, put a {% include i.html id="network_switch" %} or {% include i.html id="network_hub" %}: the servers are in the network at once.
5. On the top shelf, put a {% include i.html id="kvm_switch" %}. Then one VGA monitor, PS/2 keyboard and mouse work with all servers. Buttons **1–4** choose the one you see; the topmost is 1.

- **The network outside:** a cable into a free socket at the back. A hub has two left, a switch four, and there is BNC.
- **COM and LPT** of every server are at the back, too: modems, a terminal, a printer.
- **Floppies, cassettes and buttons** work at the front as on a tower.
- **The parts of a server:** click it with a screwdriver. **To take something off its shelf:** screwdriver and Shift; a server must be off.
- **Power:** four full servers take up to 890 W, so an ordinary cord is enough. {% include i.html id="ups" %} goes into each server.
- At home one tower is enough. Only server cases fit into the rack.
