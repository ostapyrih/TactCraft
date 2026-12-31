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
| `LOAD TCPIP ADDR=192.168.1.10` | the address of the server; it answers `PING` |
| `LOAD HTTPD` | shows [the site](../sites.html) in `SYS:WEB` |
| `LOAD DNS` | names instead of numbers. `HOST ADD SHOP 5`, `HOST DELETE SHOP`, `HOST` |
| `LOAD DHCP FROM=100 TO=199` | gives addresses to those who type `NET AUTO`. `LEASES` shows to whom |
| `MIRROR START` | makes the second disk a [mirror](../novak.html#a-mirror-so-that-nothing-gets-lost) of the first. `MIRROR` says how it is, `MIRROR STOP` ends it |
| `BACKUP SYS`, `RESTORE SYS`, `TAPE` | a [backup on a cassette](../novak.html#a-backup-on-a-cassette) |
| `CONSOLE COM1` | the console on a terminal, too. `CONSOLE OFF` ends that |
| `STARTUP` | what runs at each start. `STARTUP ADD LOAD HTTPD`, `STARTUP DELETE 4` |
| `VOLUMES`, `MEMORY`, `CONFIG`, `TIME` | disks, memory, card, time |
| `NAME` | a new name for the server |
| `DOWN`, then `EXIT` | shut down and go back to DOS |
| `HELP` | all commands |

- The files are in `C:\NOVAK\SYS`; DOS sees them, too.
- Commands in `C:\NOVAK\AUTOEXEC.NCF` run at every start.
- The log is `SYS:SYSTEM\SERVER.LOG`.
