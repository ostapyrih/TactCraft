---
heading: "TERM"
description: "A talk with whatever is at a COM port: type a command, see the answer."
floppies: [freedos, operator]
run: "term"
with: [serial_cable, radio_modem, phone_modem, repeater, bts_cabinet]
guides: [files, programming]
programs: [comm, xfer, hlr]
---
This is how you set up a radio modem, a repeater, a tower and an analyser. Two computers with a cable can simply chat.

| Command | What it does |
|---|---|
| `term` | opens COM1 |
| `term 2` | opens COM2, up to 4 |
| <kbd>Esc</kbd> | leaves |

- A radio modem answers `cmd:`, a telephone modem says `OK` to `AT`. Most devices understand `HELP`.
- Silence? Check that the device is on and that it is the right port.
- The palmtop has it, too.
