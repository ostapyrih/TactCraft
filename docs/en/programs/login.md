---
heading: "LOGIN"
description: "Logs in to a Novak server under your name. Also here: log out, change the password, list users."
floppies: [novakdos]
run: "login ivan"
guides: [novak]
programs: [novak, novakserver]
---
Start with {% include p.html id="novak" %}, which starts the network.

| Command | What it does |
|---|---|
| `LOGIN IVAN` | log in under this name |
| `LOGIN BIG/IVAN` | log in to the server `BIG` when there are several |
| `LOGOUT` | log out when you leave the computer |
| `SETPASS` | change your password |
| `WHOAMI` | your name and the server |
| `USERLIST` | who else is there |
| `SLIST` | which servers the network has |

The password does not go over the cable, so nobody can listen to it.
