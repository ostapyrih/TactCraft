---
heading: "DISKCOPY"
description: "Makes an exact copy of a whole floppy."
floppies: [freedos]
run: "diskcopy"
with: [floppy_360k_blank, floppy_720k_blank]
guides: [software]
programs: [freedos]
---
| Command | What it does |
|---|---|
| `diskcopy` | one drive: asks you to change the floppies |
| `diskcopy b:` | two drives: from A: to B: |

- Both floppies must have **the same size**. Everything on the second one is lost.
- Bought floppies are write-protected and the copy is not, so a program can keep its files there.
- A copy is not updated together with the mod.
