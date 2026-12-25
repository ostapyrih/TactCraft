---
description: "The 286 and 386 computers of TactCraft: parts, what fits what, mouse and floppy drives."
---
After the XT came the **286** and the **386**. They are faster, have more colours and use a mouse. You build them like the [first computer](first-computer.html), but from parts **of their own**.

![A 386 tower and a 286](../images/eras.png)

## Three generations

| | XT | 286 | 386 |
|---|---|---|---|
| Case | {% include i.html id="pc_case_xt" %} | {% include i.html id="pc_case_at" %} | {% include i.html id="pc_case_tower" %} |
| Board | {% include i.html id="motherboard_xt" %} | {% include i.html id="motherboard_286" %} | {% include i.html id="motherboard_386" %} |
| Processor | {% include i.html id="cpu_8086" %} | {% include i.html id="cpu_286" %} | {% include i.html id="cpu_386" %} |
| Memory, 4 places | {% include i.html id="ram_64k" %}, {% include i.html id="ram_256k" %} | {% include i.html id="ram_sipp_256k" %}, {% include i.html id="ram_sipp_1mb" %} | {% include i.html id="ram_simm_1mb" %}, {% include i.html id="ram_simm_4mb" %} |
| Power supply | {% include i.html id="psu_xt_63w" %}, {% include i.html id="psu_xt_130w" %} | {% include i.html id="psu_at_200w" %} | {% include i.html id="psu_at_250w" %} |
| Video card | {% include i.html id="card_mda" %}, {% include i.html id="card_cga" %} | {% include i.html id="card_ega" %} | {% include i.html id="card_vga" %} |
| Disk card | {% include i.html id="card_floppy_xt" %}, {% include i.html id="card_mfm_xt" %} | {% include i.html id="card_disk_at" %} | {% include i.html id="card_ide" %} |
| Floppy drive | {% include i.html id="floppy_drive_360k" %} | {% include i.html id="floppy_drive_1200k" %}, {% include i.html id="floppy_drive_720k" %} | {% include i.html id="floppy_drive_1440k" %} |
| Hard disk | {% include i.html id="hard_drive_mfm_20mb" %} | {% include i.html id="hard_drive_mfm_40mb" %} | {% include i.html id="hard_drive_ide_100mb" %} |
| Monitor | {% include i.html id="monitor_mono" %}, {% include i.html id="monitor_color" %} | {% include i.html id="monitor_ega" %} | {% include i.html id="monitor_vga" %} |
| Keyboard | {% include i.html id="keyboard_xt" %} | {% include i.html id="keyboard_at" %} | {% include i.html id="keyboard_ps2" %} |
| Mouse | none | {% include i.html id="mouse_serial" %} | {% include i.html id="mouse_ps2" %} |
| Most memory | 640 KB | 4 MB | 16 MB |
| Shell | [Otaman Commander](software.html#shells) | [Vikna 2.1](software.html#shells) | [Vikna 3.1](software.html#shells) |

{% include i.html id="card_disk_at" %} runs both the floppy drives and the hard disk, and so does {% include i.html id="card_ide" %}. They need no separate floppy controller.

## What fits what

- **Board, processor, memory and hard disk** fit only their own generation.
- **Cards:** a 286 and a 386 have six long slots and two short ones. A short card of an XT fits a long slot, but a long card does not fit an XT.
- **Floppy drives:** an older one fits a newer case, not the other way round.
- **Keyboard:** {% include i.html id="keyboard_at" %} also fits a 386, {% include i.html id="keyboard_ps2" %} only a 386.
- **Monitor:** it understands only its own card, EGA with EGA and VGA with VGA.

> Programs are sold on two kinds of floppies: **5.25"** and **3.5"**. Buy the one that you have a drive for, [see here](software.html#which-floppy-to-buy).
{: .warn}

## Floppies

| Floppy | Drives that read it |
|---|---|
| {% include i.html id="floppy_360k_blank" %} | 360 KB, 1.2 MB |
| {% include i.html id="floppy_1200k_blank" %} | 1.2 MB |
| {% include i.html id="floppy_720k_blank" %} | 720 KB, 1.44 MB |
| {% include i.html id="floppy_1440k_blank" %} | 1.44 MB |

Format a blank one first, for example with `FORMAT B:`.

## Mouse

1. Put the mouse at most **3 blocks** from the computer.
2. <kbd>Shift</kbd> + right-click with an empty hand takes its plug. Then click the case.
3. Type `MOUSE` in DOS. The driver is on the Vikna floppy.
4. Open the screen and **click it**: now the mouse controls the computer. The middle button lets it go.

| Mouse | Where | For |
|---|---|---|
| {% include i.html id="mouse_serial" %} | COM port | a 286, and a 386 with a COM card |
| {% include i.html id="mouse_ps2" %} | round socket | only a 386 |

A mouse at COM **takes the port**; a modem needs another one. `MOUSE` looks at COM1 and COM2.

## Small and large COM ports

{% include i.html id="card_serial_at" %} has 9 pins and {% include i.html id="card_serial" %} has 25. When a plug does not go in, put {% include i.html id="adapter_db25_de9" %} into your inventory and click again: it goes in by itself.

## Speed

A 286 is about 4 times as fast as an XT, a 386 about 12 times. That also makes a 386 cost a server more: its owner can [lower the speed](server.html).
