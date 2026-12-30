---
heading: "SERVER"
description: "The server system Novak NetWork 3.11: keeps shared files for other computers."
floppies: [novak]
run: "server"
with: [server_tower, card_ne2000, ups]
guides: [novak]
programs: [novak, login]
---
Only for a 386 with 2 MB of memory or more. It starts from DOS and takes the whole computer.

| Command | What it does |
|---|---|
| `USER ADD`, `DELETE`, `PASSWORD`, `LIST` | users |
| `GRANT R`, `RW` or `NONE` | rights to a directory: `GRANT RW IVAN VOL1:GAMES` |
| `RIGHTS` | who may use what |
| `CONNECTIONS` | who is there. `CONNECTIONS CLEAR 2` throws out the second |
| `QUEUE` | the printer and what waits for it. `QUEUE DELETE 3` cancels job 3 |
| `LOAD MONITOR` | how busy it is, memory, network |
| `VOLUMES`, `MEMORY`, `CONFIG`, `TIME` | disks, memory, card, time |
| `NAME` | a new name for the server |
| `DOWN`, then `EXIT` | shut down and go back to DOS |
| `HELP` | all commands |

- The files are in `C:\NOVAK\SYS`; DOS sees them, too.
- Commands in `C:\NOVAK\AUTOEXEC.NCF` run at every start.
- The log is `SYS:SYSTEM\SERVER.LOG`.
