---
heading: "CAPTURE"
description: "Prints on the printer of a Novak server from any computer of the network."
floppies: [novakdos]
run: "capture"
with: [printer_dot_matrix, printer_paper, card_parallel]
guides: [novak, printer]
programs: [novak, login, edit]
---
One printer for everybody. It stands beside the server, with its cable in the LPT port of the server.

| Command | What it does |
|---|---|
| `CAPTURE` | what you print on LPT1 goes to the server from now on |
| `CAPTURE OFF` | print on your own printer again |
| `QUEUE` | how the printer is, and what waits for it |
| `QUEUE 3` | cancels your job number 3 |

- Then print as always: <kbd>F7</kbd> in {% include p.html id="edit" %}, or `COPY A.TXT PRN`. You need no LPT port of your own.
- A job goes to the paper when the program ends or is silent for 5 seconds.
- **No paper, or the printer is off?** Nothing is lost: the queue waits on the disk of the server, even when that is restarted.
- `CAPTURE` works until the computer is switched off. To have it always, add it to `C:\FDAUTO.BAT` after `CALL NOVAK`.
- On the server itself: `QUEUE`, `QUEUE DELETE 3`.
