---
description: "Floppies and programs in TactCraft: who sells them and how to copy them."
---
Hardware is crafted, **programs are bought** from a programmer villager.

![A programmer next to a counter](../images/programmer.png)

## Finding a programmer

1. Make a {% include i.html id="software_counter" %} and place it near an unemployed villager.
2. Each programmer works for **one company** and sells only its programs. FreeDOS and blank floppies they all have.
3. The wrong company? As long as you **have not traded**, break the counter and place it again: the company may change.
4. Trade to unlock the expensive floppies: they buy paper, later redstone, copper, quartz and diamonds.

## What they sell

| Floppy | Company | Level | Emeralds | What is on it |
|---|---|---|---|---|
| {% include i.html id="floppy_360k_blank" %} | all | 1 | 1 | for your files; can be crafted too |
| {% include i.html id="floppy_360k_freedos" %} | all | 1 | 5 | the system DOS, `TERM`, `XFER`, `DISKCOPY` |
| {% include i.html id="floppy_360k_office" %} | MidSoft | 2 | 7 | the editor `EDIT` with printing, a sample letter and price list |
| {% include i.html id="floppy_360k_vikna" %} | MidSoft | 3 | 11 | a graphical shell |
| {% include i.html id="floppy_360k_dev" %} | Borshland | 2 | 9 | `EDIT`, an assembler, examples |
| {% include i.html id="floppy_360k_pbx" %} | Dzvin Systems | 2 | 12 | `PBX` for a telephone exchange |
| {% include i.html id="floppy_360k_comm" %} | Hayloft | 2 | 7 | `COMM` for calls with a modem, `XFER` |
| {% include i.html id="floppy_360k_bbs" %} | Hayloft | 3 | 14 | `BBS`, your own bulletin board |
| {% include i.html id="floppy_360k_operator" %} | Sota Telecom | 2 | 18 | `MSC` and `HLR` for a [mobile network](mobile.html) |
| {% include i.html id="floppy_360k_net" %} | Hayloft | 3 | 10 | [network](network.html): shared files, chat, a bridge by radio |

## Moving a program to the hard disk

Then you no longer need the floppy. Insert it into drive A: and type, for example:

```
copy a:edit.com c:\freedos
```

Now `edit` works in every directory. For all files at once: `copy a:*.* c:\freedos`.

After an update of the mod the programs on your disk **stay as old as they were**. New floppies have the new ones; copy them the same way.

## Copying a floppy

Type `DISKCOPY` and swap the floppies when it asks. With two drives: `DISKCOPY B:`. The copy is not protected, and you may give it away or sell it.

## Vikna

`INSTALL` on its floppy copies the shell to the disk, `INSTALL AUTO` also starts it with the computer. The arrows choose, <kbd>Enter</kbd> opens, <kbd>F10</kbd> is the menu, <kbd>F1</kbd> helps. There is no mouse.

Vikna only starts other programs. Buy `EDIT`, `COMM`, `BBS` and `PBX` separately, copy them to `C:\FREEDOS`, and they appear on its desktop.

The **Network** menu runs the [network](network.html). It needs the Network floppy, copied to the disk with its `INSTALL`.
