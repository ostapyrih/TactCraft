---
description: "A screen and a keyboard without a computer inside: a second seat at the same computer or server."
guides: [novak, modem, connections]
with: [serial_cable, card_serial, phone_modem, server_tower]
---
{% include chain.html c="serial_terminal|serial_cable:12|server_tower" %}

1. Plug the terminal in, it takes the earthed cord.
2. Connect it to the computer with a {% include i.html id="serial_cable" text="COM cable" %}, up to **12 blocks**.
3. Tell the computer about it:

| Where | What to type |
|---|---|
| Novak server | `console com1` |
| DOS | `remote com1`, the program {% include p.html id="remote" %} |

- **Without a computer:** connect the terminal to a {% include i.html id="phone_modem" text="modem" %} and type `ATDT102`. So you can read a BBS.
- Text only: no graphics, no mouse, no Vikna.
- The button beside the screen changes the speed: 9600, 2400 or 1200. Usually it is 9600.
