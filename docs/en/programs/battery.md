---
heading: "BATTERY"
description: "How much charge a palmtop has left, and how long it lasts."
floppies: [drives]
run: "battery"
with: [palmtop_dos]
guides: [palmtop, power]
programs: [drvlink]
---
It shows the percentage, whether the palmtop is charging and about how much time is left.

- New palmtops have it. For one from before version 0.13 of the mod take it from the floppy: `install battery`.
- On a desktop computer it says that there is no battery.
- **In your own `.BAT`:** `ERRORLEVEL` is the percentage, or 255 without a battery.
