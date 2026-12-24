---
description: "How to build your first computer in TactCraft: parts, cables, installing FreeDOS."
---
From empty hands to DOS on a hard disk. Click the name of an item for its recipe.

## 1. Make the parts

| Number | Item | What for |
|---|---|---|
| 1 | {% include i.html id="screwdriver" %} | opens the case |
| 1 | {% include i.html id="pc_case_xt" %} | the rest goes in here |
| 1 | {% include i.html id="motherboard_xt" %} | |
| 1 | {% include i.html id="cpu_8086" %} | |
| 1 | {% include i.html id="bios_chip" %} | |
| 2 | {% include i.html id="ram_256k" %} | 512 KB, enough for every program |
| 1 | {% include i.html id="card_mda" %} | green text |
| 1 | {% include i.html id="card_floppy_xt" %} | the floppy drive needs it |
| 1 | {% include i.html id="floppy_drive_360k" %} | |
| 1 | {% include i.html id="card_mfm_xt" %} | the hard disk needs it |
| 1 | {% include i.html id="hard_drive_mfm_20mb" %} | |
| 1 | {% include i.html id="psu_xt_130w" %} | 63 W do not start a hard disk |
| 1 | {% include i.html id="monitor_mono" %} | |
| 1 | {% include i.html id="video_cable" %} | |
| 1 | {% include i.html id="keyboard_xt" %} | has its own cord |

Want colour? Take {% include i.html id="card_cga" %} and {% include i.html id="monitor_color" %} instead of the green pair. They cannot be mixed.

## 2. Fill the case

1. Place the case and click it with the screwdriver.
2. Put the **motherboard** in first. Nothing else has a place without it.
3. Add the other parts. Pick one up with the mouse, and the places where it fits light up green.
4. The side of the window says what is still missing. When everything is there, it says “Ready to start”.

![The case window with parts](../images/case.png)

## 3. Connect it

{% include chain.html c="monitor_mono|video_cable:4|pc_case_xt|:3|keyboard_xt" %}

1. Place the monitor on the case or next to it. Click the monitor with the **video cable**, then the case.
2. Just place the keyboard within 3 blocks. It connects itself.
3. With VoltCraft, plug in **both the computer and the monitor**. Craft an [earthed mains cord](power.html) for each, click the device with it, then a socket. The socket has to be within 3 blocks.

## 4. Buy FreeDOS

The {% include i.html id="floppy_360k_freedos" %} is sold, not crafted.

1. Make a {% include i.html id="software_counter" %} and place it in a village near an unemployed villager, who becomes a programmer.
2. FreeDOS costs 5 emeralds from any programmer, from the first level on. Sometimes the wandering trader has it too.

No villages? The owner of the world can [switch a recipe on](server.html).

## 5. Install the system

1. Click the drive with the floppy to insert it.
2. Press the **power switch** on the case with an empty hand.
3. Click the monitor or the keyboard to type. <kbd>Shift</kbd> + <kbd>Esc</kbd> leaves the screen.
4. The setup does everything itself and only asks for a key. After the first step it restarts the computer, so **leave the floppy in**.
5. When you see `FreeDOS is installed. Take out the floppy now`, take it out: click the lever of the drive, then the floppy that comes out. Press a key.

This takes some minutes, because the disk is as fast as a real one. When you see `C:\>`, it worked.

![Installing FreeDOS](../images/freedos.png)

## Next

- [Using DOS](dos.html), if you have never seen it.
- [What else to buy](software.html).
- A trap for beginners: floppies with programs are **write-protected**. Save your files on the hard disk or on a {% include i.html id="floppy_360k_blank" text="blank floppy" %}.
