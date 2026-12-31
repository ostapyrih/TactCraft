---
description: "The case of a 386 server: two SCSI disks, up to 16 MB of memory, made to run all day."
guides: [novak, newer-computers, power]
with: [motherboard_386, card_scsi, hard_drive_scsi_300mb, psu_server]
---
- You build it like {% include i.html id="pc_case_tower" %}: board, processor, memory, cards, floppy drives and keyboard are the same.
- **Its own parts:** {% include i.html id="card_scsi" %}, {% include i.html id="hard_drive_scsi_300mb" %} and {% include i.html id="psu_server" %}. IDE and MFM disks do not fit.
- **The second disk** goes to the lower right place, beside the floppies. To DOS it is a disk of its own, which you have to partition and format.
- **The system:** {% include i.html id="floppy_720k_novak" %} gives all computers in the network [a shared drive `F:`](../novak.html). Without it this is an ordinary computer with large disks.
- **Power:** a socket within 3 blocks and an earthed cord. For power cuts, fit {% include i.html id="ups" %}.
- **To take it as a whole:** switch it off, then {% include i.html id="screwdriver" %} and Shift + right-click. That way you move it or put it into a {% include i.html id="server_rack" %}.
