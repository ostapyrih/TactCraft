---
heading: "HLR"
description: "The subscribers of a mobile network: change a number, bar somebody, name the network."
floppies: [operator]
run: "hlr"
with: [hlr_rack, sim_card, serial_cable]
guides: [mobile]
programs: [msc, term]
---
It opens the subscriber register at **COM2**. If that is at COM1, type `hlr 1`. <kbd>Esc</kbd> leaves.

| Command | What it does |
|---|---|
| `LIST` | all subscribers |
| `NUM 5001 5777` | change a number; it has 4 digits |
| `BAR 5001`, `UNBAR 5001` | lock out, let in again |
| `DEL 5001` | forget a subscriber; the card is dead then |
| `NAME SOTA` | the name that telephones show |
| `ROAM NORD ON` | let the subscribers of the network NORD in |

- **The register itself** gives out new numbers: click it with a SIM card.
- DOS runs one program at a time, so `MSC` on this computer stands still while `HLR` is open. A second computer helps.
