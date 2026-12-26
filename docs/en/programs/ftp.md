---
heading: "FTP"
description: "Takes files from another computer in the network and leaves yours there."
floppies: [net]
run: "ftp 192.168.1.5"
guides: [network]
programs: [share, net, xfer]
---
`SHARE` has to run on that computer. User `guest`, password `guest`.

| Command | What it does |
|---|---|
| `DIR`, `CD` | files, another directory |
| `GET letter.txt` | take a file |
| `PUT letter.txt` | leave one of yours |
| `QUIT` | exit |

When both computers have Vikna, Workgroups is easier.
