---
heading: "MOZAIKA"
description: "A web browser: shows pages of other computers in the network, or of your own disk."
floppies: [net]
run: "mozaika 10"
with: [card_ne1000, card_ne2000, card_wavelan]
guides: [sites, network]
programs: [websrv, novakserver, net]
---
Start the network first: {% include p.html id="net" %}. Pages on your own disk need none: `mozaika c:\web\index.htm`.

The address is the number of a computer (`mozaika 10`), a number with its network (`mozaika 2.5`) or [a name](../novak.html#names-and-addresses): `mozaika shop`.

| Key | What it does |
|---|---|
| <kbd>↓</kbd>, <kbd>↑</kbd>, <kbd>Tab</kbd> | the next link, or the one before |
| <kbd>Enter</kbd> | open it, or press a button |
| <kbd>Backspace</kbd> | back |
| <kbd>F2</kbd> | another address |
| <kbd>F3</kbd> | save the page as a file |
| <kbd>F4</kbd> | save what the link leads to |
| <kbd>F5</kbd> | load it again |
| <kbd>F1</kbd> | help |

- **Programs and archives** are not shown; it asks where to save them.
- **In a form** just type: choose the field with an arrow or <kbd>Tab</kbd>.
- Vikna has the icon "Mozaika", and there you can click links with the mouse.
- It shows no pictures, only the words that stand for them.
