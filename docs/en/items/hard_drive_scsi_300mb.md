---
description: "The largest hard disk: 300 MB, only for a server."
guides: [newer-computers]
with: [card_scsi, server_tower]
---
- Needs {% include i.html id="card_scsi" %} and fits only {% include i.html id="server_tower" %}, which has room for two.
- Takes a lot of power: 12–17 W, 35 while it starts.
- **As a second disk in DOS:** `fdisk /auto 2`, restart, then `format d: /q /u`. This erases all that was on it.
