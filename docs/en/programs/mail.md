---
heading: "MAIL"
description: "Letters between the users of a Novak server. They wait in a box until the other one logs in."
floppies: [novakdos]
run: "mail"
guides: [novak]
programs: [novak, login, talk]
---
First {% include p.html id="novak" %} and your own name. When you log in, you see whether there are new letters.

| Command | What it does |
|---|---|
| `MAIL` | opens your box |
| `MAIL OLENA` | writes to OLENA at once |
| `MAIL OLENA A.TXT` | sends a text file |
| `MAIL EVERYONE A.TXT` | sends it to all |

In the box:

| Key | What it does |
|---|---|
| <kbd>1</kbd>–<kbd>9</kbd> | read a letter. `*` means new |
| <kbd>Enter</kbd> | the next new one |
| <kbd>W</kbd> | write. A line with only a dot sends the letter, <kbd>Esc</kbd> throws it away |
| <kbd>A</kbd>, <kbd>D</kbd> | answer or delete the letter you are reading |
| <kbd>O</kbd>, <kbd>N</kbd> | older letters, the newest ones |

- **A long letter** is easier to type in {% include p.html id="edit" %} and to send as a file.
- **The name of the sender** comes from the server, nobody can fake it.
- A box holds up to 100 letters of up to 64 KB. They are in `F:\SYS\MAIL`, and nobody sees those of others.
- Vikna has the icon "Mail".
