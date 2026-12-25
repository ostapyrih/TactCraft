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
| {% include i.html id="floppy_360k_otaman" %} | Otaman Computing | 2 | 8 | a [shell](#shells) for an XT, without a mouse |
| {% include i.html id="floppy_360k_vikna" %} | MidSoft | 3 | 11 | a [shell](#shells) for a 286 and the mouse driver |
| {% include i.html id="floppy_360k_vikna3" %} | MidSoft | 4 | 16 | a [shell](#shells) for a 386 and the mouse driver |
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

## Shells

A shell shows your files on the screen, so that you do not have to type commands. Each computer has its own:

| Computer | Shell | Controls | Command |
|---|---|---|---|
| XT, palmtop | **Otaman Commander** | keys | `OC` |
| 286 | **Vikna 2** | mouse or keys | `VIKNA` |
| 386 with VGA | **Vikna 3** | mouse or keys | `VIKNA` |

`INSTALL` on its floppy copies it to the disk, `INSTALL AUTO` also starts it with the computer.

**Otaman Commander:** two folders side by side. <kbd>Tab</kbd> goes to the other one, <kbd>Enter</kbd> opens, <kbd>F5</kbd> copies to the other side, <kbd>Ins</kbd> marks files, <kbd>F2</kbd> shows programs and the network. The bottom line names all the keys, and what you type is a command for DOS.

![Otaman Commander](../images/otaman.png)

**Vikna:** two clicks open, menus are at the top, <kbd>F1</kbd> helps. For the mouse start `MOUSE` from the same floppy first; `INSTALL AUTO` does it for you. Without a mouse use the arrows, <kbd>Enter</kbd> and <kbd>F10</kbd>.

![Vikna 3](../images/vikna3.png)

Shells only **start** other programs. Buy `EDIT`, `COMM`, `BBS` and `PBX` separately, copy them to `C:\FREEDOS`, and they appear in them. The [network](network.html) menu needs the Network floppy, copied to the disk with its `INSTALL`.
