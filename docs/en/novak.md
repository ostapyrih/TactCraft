---
description: "A Novak NetWork server in TactCraft: drive F: for all computers, users, passwords and rights."
---
One computer keeps files for everybody. The others get a **drive `F:`**, and `DIR`, `COPY` and every program work with it as usual. You see only what you may use.

{% include chain.html c="server_tower|network_utp_cable:100|network_hub|network_utp_cable:100|pc_case_xt" %}

## Why not SHARE

| | {% include p.html id="share" %} and {% include p.html id="ftp" %} | Novak |
|---|---|---|
| The computer with the files | any, but it is busy | a 386 that does nothing else |
| People at a time | one | up to 50 |
| How to use a file | copy it to your computer | open it on `F:` |
| Passwords | one for all | one for each |
| Mail, chat, printer | only a chat for two | for everybody |

## Set up the server

You need a 386: {% include i.html id="server_tower" %} or an ordinary tower, with **2 MB of memory** or more, a hard disk with FreeDOS and {% include i.html id="card_ne2000" %}. More memory makes it faster: all of it keeps what was read from the disks.

1. Put in {% include i.html id="floppy_720k_novak" %}: `a:`, `install`, then `c:`.
2. Type `server`. DOS ends here, the computer is only a server now.
3. Give the server a name and choose a password for **SUPERVISOR**, the user who may do everything.

Prepare a **second disk** in DOS before that: `fdisk /auto 2`, restart, `format d:`. It becomes volume `VOL1`.

To start the server together with the computer add `C:\NOVAK\SERVER` to `C:\FDAUTO.BAT`.

## Add people

Type all this at the server itself:

| Command | What it does |
|---|---|
| `USER ADD IVAN` | a new user with an own directory; it asks for a password |
| `USER PASSWORD IVAN` | a new password when the old one is forgotten |
| `GRANT RW IVAN VOL1:GAMES` | let a user read and change a directory |
| `GRANT R EVERYONE VOL1:GAMES` | let all users read it |
| `GRANT NONE IVAN VOL1:GAMES` | forbid it |
| `RIGHTS` | who may use what |

Make the directory first: log in as SUPERVISOR on another computer and type `md f:\vol1\games`.

> The user `GUEST` is there from the start and has no password: it reads `SYS:PUBLIC`. Type `USER DELETE GUEST` if you do not want it.
{: .warn}

## Log in from another computer

Any computer with a network card will do, from an XT to a 386.

1. Install {% include i.html id="floppy_360k_novakdos" %}: `a:`, `install`. Take out the floppy and restart.
2. Type `novak`, then your name and password.
3. Type `f:`. You are in your own directory.

| Directory | For whom |
|---|---|
| `F:\SYS\USERS\IVAN` | yours alone, if you are IVAN |
| `F:\SYS\PUBLIC` | everybody reads it |
| `F:\VOL1` | the second disk, for those who may |

- **In Vikna** open the icon "Novak server", in Otaman choose "Novak server..." in the <kbd>F2</kbd> menu. After that `F:` is among the drives.
- **Leaving the computer?** Type `logout`, or the next one works under your name.
- **To start it with the computer** add `CALL NOVAK` to `C:\FDAUTO.BAT`.

All commands: {% include p.html id="novak" %} and {% include p.html id="login" %}.

## Mail, chat and a printer for everybody

- **A letter:** `mail olena`. It waits in the box until OLENA logs in. {% include p.html id="mail" %}
- **A chat:** `talk`, and all who typed `talk`, too, see you. {% include p.html id="talk" %}
- **Printing:** connect {% include i.html id="printer_dot_matrix" %} to the server ({% include i.html id="card_parallel" %}) and type `capture` on your own computer. {% include p.html id="capture" %}

![A letter in a window of Vikna](../images/novak_mail.png)

The server can show [a web site with a guest book](sites.html#a-site-that-is-always-there), too.

## Watch it and switch it off

- `LOAD MONITOR` or <kbd>Alt</kbd>+<kbd>Esc</kbd> shows how busy it is, memory, network frames and how many are there. `CONNECTIONS` tells who.
- **Before switching off** type `DOWN`, then `EXIT`. Then everything is saved for certain.
- Fit {% include i.html id="ups" %} for power cuts.

## Not working?

| What you see | What to do |
|---|---|
| `No server answers` | is the server on, is the cable whole? A coaxial line needs two terminators |
| `DOS has no letter F:` | FreeDOS from an older version of the mod. Install the client with `install` and restart |
| `Type NOVAK first` | the network is not started, type `novak` |
| a file does not open | somebody is writing to it. Try when they have finished |
| the server was restarted | type `login` again |
| `VOL1 cannot be mounted` | the second disk has no partition or is not formatted |

The server works while the land around it is loaded, like any computer.
