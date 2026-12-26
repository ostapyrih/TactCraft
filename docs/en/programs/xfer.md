---
heading: "XFER"
description: "Sends a file to another computer by cable, radio modem or telephone."
floppies: [freedos, comm, bbs]
run: "xfer get"
with: [serial_cable, radio_modem, phone_modem]
guides: [files, modem]
programs: [comm, bbs, ftp, drvlink]
---
Start it first where the file is **received**, then where it is **sent**:

| Who | Command |
|---|---|
| receives | `xfer get` |
| sends | `xfer send letter.txt` |

| Where to put it | Command |
|---|---|
| into a directory | `xfer get c:\games` |
| on floppy B: | `xfer get b:` |
| under another name | `xfer get c:\new.txt` |
| from COM2 | `xfer get c:\games 2` |

- It sends damaged pieces again by itself.
- During a call start it from `COMM`: <kbd>Alt</kbd>+<kbd>S</kbd> sends, <kbd>Alt</kbd>+<kbd>R</kbd> receives.
- <kbd>Esc</kbd> stops it.
