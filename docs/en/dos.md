---
description: "The DOS commands that players of TactCraft need most."
---
DOS waits for a command after `C:\>`. Type it and press <kbd>Enter</kbd>. Capitals or not, it does not matter.

## The most useful ones

| Type | What happens |
|---|---|
| `dir` | lists the files in this directory |
| `dir /w` | the same, shorter |
| `a:` | goes to the floppy |
| `c:` | back to the hard disk |
| `md games` | makes a directory GAMES |
| `cd games` | goes into it |
| `cd ..` | one level up |
| `type list.txt` | shows a text |
| `copy a:edit.com c:\freedos` | copies a file |
| `del old.txt` | deletes a file |
| `ren old.txt new.txt` | renames it |
| `cls` | clears the screen |
| `format a:` | prepares a blank floppy, **everything on it is lost** |
| `mem` | shows the free memory |

A program starts by its name: `edit`, `term`, `xfer`.

## Disks

- **A:** is the first floppy drive, **B:** the second, **C:** the hard disk.
- A file name has up to 8 letters, a dot and up to 3 more: `LETTER.TXT`.

## Keys

| Key | What it does |
|---|---|
| <kbd>Shift</kbd> + <kbd>Esc</kbd> | leave the computer, it keeps running |
| <kbd>Ctrl</kbd> + <kbd>C</kbd> | stop a command |
| <kbd>Ctrl</kbd> + <kbd>V</kbd> | paste text copied outside the game |
| <kbd>F3</kbd> | repeat the last command |
| <kbd>F8</kbd> while it starts | choose what to boot from |
| <kbd>Del</kbd> while it starts | BIOS setup: time and order of the disks |

**Power**, **Reset** and **Ctrl+Alt+Del** are buttons next to the screen.

## Pasting text from outside

Copy text in a browser or anywhere else, sit down at the computer and press <kbd>Ctrl</kbd>+<kbd>V</kbd> or the **Paste** button next to the screen. The computer types it as if you did, so it works everywhere: at the prompt, in `EDIT`, in `TERM`, in programs for Vikna.

- **A long text** takes a while. Any key stops it.
- **At the prompt** every line runs as a command, so look at what you paste.
- **Letters outside the English alphabet** are not on this keyboard: accents are dropped, the rest becomes `?`.
- **The limit** is 30,000 characters at a time.

## Starting something by itself

The commands in `C:\FDAUTO.BAT` run at every start. Open it with `edit c:\fdauto.bat` and add a line at the end, such as `pbx`. If there is a line `vikna`, write **above** it: what is below waits until you leave Vikna.

**The keys <kbd>F1</kbd> to <kbd>F12</kbd>** belong to the computer while you sit at it; Minecraft does not see them. A screenshot from there: <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>F2</kbd>, full screen: <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>F11</kbd>.
