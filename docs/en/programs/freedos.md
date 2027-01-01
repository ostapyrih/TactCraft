---
heading: "FreeDOS"
description: "The system of the computer: it starts programs and keeps files on the disk. No other program works without it."
floppies: [freedos]
guides: [first-computer, dos]
programs: [diskcopy, edit]
---
This is the first floppy to buy.

1. Put the floppy into drive A: and switch the computer on.
2. The setup prepares the hard disk and copies the system by itself, and the computer restarts. **Leave the floppy in** until it asks you to take it out.
3. `C:\>` means that the system is ready.

**A fresh start.** Put this floppy into a computer that has a system already and restart it: <kbd>Ctrl</kbd>+<kbd>Alt</kbd>+<kbd>Del</kbd>. <kbd>E</kbd> twice erases **all of disk C:** and installs a clean system, <kbd>Enter</kbd> installs the system again and keeps your files, <kbd>Esc</kbd> changes nothing.

| Command | What it does |
|---|---|
| `dir` | shows the files |
| `cd c:\games`, `cd ..` | enter a directory, leave it |
| `copy a:*.* c:\games` | copies |
| `del`, `ren`, `md` | delete, rename, make a directory |
| `mem` | how much memory is free |

There are also `XCOPY`, `FORMAT`, `FDISK`, `ATTRIB` and `DELTREE`. The palmtop comes with FreeDOS. If it is damaged, [install it again from the card](../palmtop.html#installing-freedos-again).
