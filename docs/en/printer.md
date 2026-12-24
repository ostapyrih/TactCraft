---
description: "Connecting a printer in TactCraft and printing from DOS."
---
{% include chain.html c="pc_case_xt|parallel_cable:4|printer_dot_matrix" %}

1. Put a {% include i.html id="card_parallel" %} into the case.
2. Place the printer within 4 blocks and plug it in.
3. Click the case with a {% include i.html id="parallel_cable" text="printer cable" %}, then the printer.
4. Click the printer with a pack of {% include i.html id="printer_paper" text="paper" %}.

## Printing

| From | How |
|---|---|
| DOS | `copy letter.txt lpt1` |
| a single line | `echo Hello>lpt1` |
| the editor `EDIT` | <kbd>F7</kbd> |

Click the printer with an empty hand to tear the sheets off. A printout can be read, given away and sold.

Only text is printed, no pictures. `EDIT` is on the {% include i.html id="floppy_360k_office" %}.
