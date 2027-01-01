---
heading: "Vikna 2.1 and 3.1"
description: "A desktop with icons, windows and a mouse instead of commands."
floppies: [vikna2, vikna3]
run: "vikna"
with: [pc_case_at, pc_case_tower]
guides: [software, newer-computers]
programs: [mouse, notepad, paint, workgrp, oc]
---
![Vikna 3.1](../../images/vikna3.png)

| Version | Computer | Screen |
|---|---|---|
| **2.1** | 286 | EGA or VGA with 16 colours, CGA with two |
| **3.1** | 386 | VGA only |

1. Insert the floppy and type `install`. It installs the driver for the mouse, too, and from then on Vikna opens together with the computer. To avoid that, type `install manual`.
2. Two clicks open an icon, the menu is at the top.

| Key | What it does |
|---|---|
| <kbd>Enter</kbd>, <kbd>Backspace</kbd>, <kbd>Esc</kbd> | open, leave the directory, desktop |
| <kbd>F2</kbd> | run a command |
| <kbd>F5</kbd>, <kbd>F6</kbd>, <kbd>F8</kbd> | copy, move, delete |
| <kbd>F9</kbd> | read the disk again after changing a floppy |
| <kbd>F10</kbd>, <kbd>Alt</kbd>+<kbd>X</kbd> | menu, exit to DOS |

- It **only starts** other programs; they are sold separately. After `INSTALL` their icons appear by themselves: `BASIC` from the Programming floppy, `Game kit` from the game kit. No icon? Then Vikna is an old one: install it again from a new floppy.
- `Add to desktop` in the File menu adds any other program.
- One program runs at a time.
- Put your own lines in `C:\FDAUTO.BAT`, such as `CALL NET`, **above** `vikna`, or they wait until you leave it.
