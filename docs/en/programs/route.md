---
heading: "ROUTE"
description: "Makes a router of a computer with two network cards: it joins two networks without mixing them."
floppies: [net]
run: "route 1.1 2.1"
with: [card_ne1000, card_ne2000, card_wavelan, network_switch]
guides: [network, novak]
programs: [net, gate, ping]
---
{% include chain.html c="network_switch|network_utp_cable:100|pc_case_at|network_utp_cable:100|network_hub" %}

1. Put two network cards into a computer and connect each to its own network.
2. Type `route 1.1 2.1`: the first card is number 1 in network 1, the second is number 1 in network 2. The first is the one that comes earlier in the slots.
3. In network 2 type `net 2.5`, `net 2.6` and so on, on each computer.

- From then on `route` is enough, it remembers everything. Add `CALL ROUTE` to `C:\FDAUTO.BAT` and it starts by itself.
- <kbd>Esc</kbd> stops it. While `ROUTE` runs, this computer does nothing else.
- **More networks:** `route 1.1 2.1 3 2.9` says that network 3 is behind computer 2.9. A star means all others: `* 1.7`.
- Addresses from a server (`net auto`) get through a router, too.
- **Drive `F:` does not**, only web sites, `FTP`, `CHAT` and `PING`.

**`ROUTE` or `GATE`?** {% include p.html id="gate" %} makes one network out of two, by radio or a COM cable. `ROUTE` keeps them apart, each with its own numbers.
