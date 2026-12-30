---
heading: "WEBSRV"
description: "Shows the pages on this computer to the whole network."
floppies: [net]
run: "websrv"
with: [card_ne1000, card_ne2000, card_wavelan]
guides: [sites, network]
programs: [mozaika, edit, net]
---
First {% include p.html id="net" %}. The pages are in `C:\WEB`, and the first one is `INDEX.HTM`. An example is there already.

| Command | What it does |
|---|---|
| `WEBSRV` | shows `C:\WEB` |
| `WEBSRV D:\SHOP` | shows another directory |
| `WEBSRV C:\WEB 8080` | at another port; the address is `192.168.1.5:8080` then |

- The screen tells who looks at what. <kbd>Esc</kbd> ends.
- The pages are there **only while the program runs**, and the computer does nothing else meanwhile.
- It serves one visitor at a time and takes no guest books or orders. {% include p.html id="novakserver" text="A Novak server" %} does.
