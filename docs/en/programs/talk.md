---
heading: "TALK"
description: "A chat for everybody who is logged in at a Novak server."
floppies: [novakdos]
run: "talk"
guides: [novak]
programs: [novak, login, mail]
---
First {% include p.html id="novak" %} and your own name. Type and press <kbd>Enter</kbd>, <kbd>Esc</kbd> ends.

| Command | What it does |
|---|---|
| `TALK` | the common room `LOBBY` |
| `TALK GAMES` | the room `GAMES`. Only those who are in it hear it |
| `/ROOM GAMES` | go there while you talk |
| `/WHO` | who is logged in |

- Who comes later sees the last things that were said in the room. They are gone when the server starts again.
- Rooms have no lock: who knows the name gets in. For private things there is {% include p.html id="mail" %}.
- Vikna has the icon "Talk".
