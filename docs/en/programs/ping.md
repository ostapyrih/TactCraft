---
heading: "PING"
description: "Checks whether another computer in the network answers."
floppies: [net]
run: "ping 192.168.1.7"
guides: [network, problems]
programs: [net, share]
---
`ping 192.168.1.7` asks computer number 7. Start the network with `net` first.

- **It answers:** the cable and the numbers are right.
- **Silence:** the other computer answers only while `SHARE`, `CHAT` or another network program runs on it. Start `share` there and try again.
- Then check the terminators, the cable and that the numbers differ.
- `net test 7` does all this by itself and says where it is broken.
