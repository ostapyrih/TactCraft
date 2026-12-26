---
description: "A floppy drive on batteries for a COM port: floppies for the palmtop."
guides: [palmtop]
with: [palmtop_dos, serial_cable, floppy_720k_blank, floppy_360k_drives]
---
{% include chain.html c="palmtop_dos|serial_cable:12|portable_floppy_drive" %}

1. With VoltCraft, put four equal AA cells in: hold the drive and click in the air.
2. Join it to the computer with a {% include i.html id="serial_cable" text="COM cable" %}.
3. Click it with a floppy. On the palmtop it is drive `D:`.

- Reads only **3.5" floppies of 720 KB**.
- <kbd>Shift</kbd> + an empty hand takes it along.
- An ordinary computer needs the driver from the {% include i.html id="floppy_360k_drives" %}: `install link`.
