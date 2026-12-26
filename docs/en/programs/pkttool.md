---
heading: "PKTTOOL"
description: "Shows everything that goes over the network cable, for finding faults and writing programs."
floppies: [net]
run: "pkttool sniff 0x60"
guides: [network, programming]
programs: [net, ping]
---
Start the network with `net` first, then `pkttool sniff 0x60`.

It shows the packets: from whom, to whom and what is in them. When `ping` stays silent, you see here whether anybody sends anything at all. Passwords of FTP are visible, too, as in a real network of the time.
