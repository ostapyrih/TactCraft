---
heading: "MSC and VMSC"
description: "Runs a mobile network: connects calls and passes SMS on. The network works while it is running."
floppies: [operator]
run: "msc"
with: [msc_rack, bts_cabinet, serial_cable]
guides: [mobile]
programs: [hlr, pbx, term]
---
{% include chain.html c="pc_case_xt|serial_cable:12|msc_rack|trunk_cable:64|bts_cabinet|coax_cable:32|cell_antenna_omni" %}

1. Connect the switching centre to **COM1**.
2. `a:`, `install`, `c:` and then `msc`.

| Command | What it does |
|---|---|
| `LIST` | who talks now |
| `STATUS` | what is connected to the centre |
| `FIND 5001` | whether a subscriber can be reached |
| `FWD 5001 5002` | forward, `FWD 5001 -` stops it |
| `SAVE` | remember it |
| `EXIT` | leave; the network stops |

- **Numbers** are the business of `HLR`.
- **`VMSC`** is the same in a window of Vikna. They share their settings.
- Calls and messages are written to `MSC.LOG`.
