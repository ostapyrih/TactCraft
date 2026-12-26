---
heading: "DRVLINK"
description: "The drives of another computer, or a portable floppy drive, over a COM cable, with ordinary drive letters."
floppies: [drives]
run: "drvlink"
with: [serial_cable, portable_floppy_drive, palmtop_dos]
guides: [palmtop]
programs: [carddrv, xfer]
---
{% include chain.html c="palmtop_dos|serial_cable:12|pc_case_xt" %}

| Computer | What to do |
|---|---|
| **lends** its drives | `drvlink`, at COM2 `drvlink 2`. <kbd>Esc</kbd> stops it |
| **uses** them | once `install link` from the floppy, then restart |

| Drive | What it is |
|---|---|
| `D:` | the hard disk of the other computer, or the portable drive |
| `E:`, `F:` | its drives A: and B: |

- The palmtop has the driver already and needs no `install link`.
- A computer that lends its drives does nothing else meanwhile.
- About 8 KB a second. The letters can differ if you have more disks.
