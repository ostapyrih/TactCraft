---
heading: "MOUSE"
description: "The driver for a mouse. Start it once before Vikna, and the arrow begins to move."
floppies: [vikna2, vikna3]
run: "mouse"
with: [mouse_ps2, mouse_serial]
guides: [newer-computers]
programs: [vikna]
---
- After `INSTALL` from the Vikna floppy it starts together with the computer.
- It finds a PS/2 mouse, or else one at COM1 or COM2.
- It takes the port for itself: do not use a modem at the same COM port.
- To start it without Vikna, add `mouse` to `C:\FDAUTO.BAT`.
