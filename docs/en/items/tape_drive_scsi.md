---
description: "A streamer: writes backups of a server to a cassette."
guides: [novak]
with: [tape_cassette, server_tower, card_scsi]
---
Goes into the bay of a {% include i.html id="server_tower" text="server tower" %} and needs a {% include i.html id="card_scsi" text="SCSI card" %}.

1. Click the drive with a {% include i.html id="tape_cassette" text="cassette" %} to insert it. An empty hand takes it out.
2. On the Novak server: `backup sys`. The server goes on working, `tape` shows how far it is.
3. To get files back: `restore sys`, or only one: `restore sys:public\a.txt`.

- What it has over a [mirror](../novak.html#a-mirror-so-that-nothing-gets-lost): a cassette can lie in another place, and it keeps files that were deleted since.
- Only a Novak server uses it, there is no program for DOS.
