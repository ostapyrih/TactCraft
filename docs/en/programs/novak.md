---
heading: "NOVAK"
description: "Starts the network, adds drive F: from the server and asks who you are."
floppies: [novakdos]
run: "novak ivan"
with: [card_ne1000, card_ne2000]
guides: [novak]
programs: [login, novakserver, net]
---
1. Install the floppy: `a:`, `install`. Restart the computer.
2. Type `novak`, or say your name at once: `novak ivan`.
3. Type the password. Now `f:` is the server.

- Without a hard disk start it from the floppy: `a:`, `novak`.
- It works beside {% include p.html id="net" %}: you can have `F:` as well as chat and FTP.
- The driver `NVX` stays in memory until you switch off. For another letter: `NVX G`.
