---
heading: "ROUTE"
description: "Makes a router of a computer with two network cards: it joins two networks without mixing them."
floppies: [net]
run: "route 1.1 2.1"
with: [card_ne1000, card_ne2000, card_wavelan, network_switch]
guides: [network, novak]
programs: [net, gate, tracert, ping]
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

## A whole city: the table from a file

A text file holds up to 256 networks; {% include p.html id="edit" %} can write it. First come the two addresses of this computer, then always a network and the router it is behind. Notes follow a `;`.

```
10.1.0.1/24              ; the first card
10.2.0.1/24              ; the second card
10.3.0.0/16   10.2.0.9   ; a whole city in one line
10.3.50.0/24  10.1.0.4   ; but this part goes another way
*             10.1.0.7   ; all others
```

| Command | What it does |
|---|---|
| `route check city.cfg` | looks for mistakes, names the line and shows the table |
| `route load city.cfg` | starts the router and remembers the table; from then on `route` is enough |
| `route way 10.3.50.5` | shows which line counts for this address |
| <kbd>T</kbd> while it runs | the table, how many packets took each line and which routers do not answer. <kbd>T</kbd> again: the next 20 lines |

- **The mask** behind `/` says how large the network is: `/24` has 254 computers, `/16` is everything that begins with `10.3.`, `/8` everything with `10.`. Anything up to `/32` will do.
- **The most exact line wins**, the one with the longest mask. The order in the file does not matter.
- The next router has to be in one of the two networks of this computer.
- On ordinary computers type the whole address then: `net 10.1.0.5/24`. Without `/` it is `/24`, and number 1 counts as the router. `gate 10.1.0.9` names another one.
- Answers have to come back, so the routers on the other side need a way, too. A `*` line is the easiest.
- {% include p.html id="tracert" %} shows where the way ends.

**`ROUTE` or `GATE`?** {% include p.html id="gate" %} makes one network out of two, by radio or a COM cable. `ROUTE` keeps them apart, each with its own numbers.
