---
description: "Parts of an XT computer in TactCraft: what is required, where it goes and what it consumes."
---
This is about computers of the **XT** generation. Every part has its own connector, so it cannot go into a wrong place. The **286 and 386** have [their own page](newer-computers.html).

## What it needs to start

{% include i.html id="motherboard_xt" %}, {% include i.html id="cpu_8086" %}, {% include i.html id="bios_chip" %}, memory, one video card and a power supply.

## All parts

| Part | Places | Takes, W | What for |
|---|---|---|---|
| {% include i.html id="motherboard_xt" %} | 1 | 15 | the base, goes in first |
| {% include i.html id="cpu_8086" %} | 1 | 1.5–2 | |
| {% include i.html id="bios_chip" %} | 1 | 1 | |
| {% include i.html id="ram_64k" %} | 4 together | 1.5–2 | |
| {% include i.html id="ram_256k" %} | 4 together | 2–3 | |
| {% include i.html id="card_mda" %} | ISA slot | 6 | sharp green text |
| {% include i.html id="card_cga" %} | ISA slot | 6 | colour and graphics |
| {% include i.html id="card_floppy_xt" %} | ISA slot | 5 | needed by floppy drives |
| {% include i.html id="card_mfm_xt" %} | ISA slot | 9 | needed by the hard disk |
| {% include i.html id="card_serial" %} | ISA slot | 4 | one COM port |
| {% include i.html id="card_parallel" %} | ISA slot | 3 | one LPT port for a printer |
| {% include i.html id="card_sound" %} | ISA slot | 6 | [music and sound](sound.html) |
| {% include i.html id="card_ne1000" %} | ISA slot | 5 | [network](network.html) |
| {% include i.html id="floppy_drive_360k" %} | 2 | 3–12 | A: and B: |
| {% include i.html id="hard_drive_mfm_20mb" %} | 1 | 12–15, 30 at the start | disk C: |
| {% include i.html id="case_fan" %} | 1 | 2 | nearly halves the heating |
| {% include i.html id="ups" %} | 1 | | about 13 minutes without mains |
| {% include i.html id="psu_xt_63w" %} | 1 | gives 63 | enough for two floppy drives |
| {% include i.html id="psu_xt_130w" %} | 1 | gives 130 | needed for a hard disk |

There are **eight** ISA slots, and any card goes into any of them.

## How much memory

At most **640 KB**: two sets of 256 KB and two of 64 KB. All our programs are happy with 512 KB.

## Changing parts

Switch the computer off, open the case with a screwdriver and move the parts. When you take a card out, its cable comes off. Files stay on their disk, even when you move it to another computer.
