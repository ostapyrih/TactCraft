---
description: "The ender archive in TactCraft: take programs by other players and publish your own on GitHub for all worlds."
---
The {% include i.html id="ender_archive" %} is a library of programs that players wrote. It has those of your world and those that authors keep on GitHub for everybody.

{% include chain.html c="ender_archive|serial_cable:12|pc_case_xt" %}

## How to reach it

| Connect to the archive | Who comes in | With |
|---|---|---|
| {% include i.html id="serial_cable" %} to a computer | the computer beside it, from an XT to a palmtop | {% include p.html id="comm" %}, press Enter |
| {% include i.html id="phone_modem" %} | whoever calls | {% include p.html id="comm" %}, as on a BBS |
| {% include i.html id="radio_modem" %} | whoever is in range | {% include p.html id="comm" %}, begin each line with `ARCHIVE`, as in `archive list` |
| {% include i.html id="network_utp_cable" %} to a hub | the whole network, several people at once | {% include p.html id="ftp" %} `192.168.1.250` |

The serial port has one conversation: while somebody takes a program, others wait. Use the network for big programs, they take long by telephone and radio.

## By radio

You need **two** {% include i.html id="radio_modem" text="radio modems" %}: one at the archive, one at the computer.

{% include chain.html c="ender_archive|serial_cable:12|radio_modem" %}
{% include chain.html c="radio_modem|serial_cable:12|pc_case_xt" %}

1. With VoltCraft, plug in both modems and the archive, each through [its adapter](power.html#small-devices-and-adapters).
2. Click each modem and set **the same** frequency, speed and mode.
3. Click the archive with an empty hand: it has to say that it is connected by a radio modem.
4. Type `repo login` or `repo list` at the computer. The first line has to be `Ender archive: by radio.`

Commands and files go this way: computer → two modems → archive → GitHub. Only the window for the login is opened by the game itself, because you type your password on the page of GitHub.

## The easy way: REPO

{% include p.html id="repo" %} takes a program from the archive and installs it by itself:

| Command | What it does |
|---|---|
| `repo list` | shows all there is |
| `repo install cave` | installs it, and the word `cave` starts it |
| `repo source cave` | takes its source, to change it |

Without `REPO` you can do the same by hand with `COMM`:

## Commands

| Command | What it does |
|---|---|
| `LIST`, `NEW`, `TOP` | all programs, the newest, the most liked on GitHub |
| `GAMES` | only games for the Simeiko console |
| `FIND GAME` | looks through names, descriptions and authors |
| `INFO SNAKE` | author, version, what it needs, files |
| `GET SNAKE` | takes it, then press **Alt+R** in `COMM` |
| `GET IVAN/SNAKE` | when there are several called `SNAKE` |
| `PUT` | gives your own, then press **Alt+S** |
| `DELETE SNAKE` | deletes your own, with its password |

In the list, `here` after the name means a program of your world, anything else is the author on GitHub.

**On a network** any name and password will do for `FTP`. `get list.txt con` shows the whole list. Then `cd snake` and `mget *.*`; programs from GitHub are in `cd github/ivan/snake`. `FTP` cannot give programs.

## Give a program to your world

Type `PUT`. The archive asks for a name, a description, your name, what the program needs, and a password. Then send the files one by one: **Alt+S** in `COMM`. Press Enter after the last one.

To replace it later, use `PUT` with the same name and password. **Never use a real password**, and on the radio everybody hears it.

## Give a program to all worlds

**The easiest way is in the game.** The program {% include p.html id="repo" %} on the programming floppy makes the repository, sets the topic and sends the files.

**Or on the website.** You need a free account on [GitHub](https://github.com).

1. Make a public repository and put the files of your program into it.
2. Add a file `tactcraft.json` at the top:

```json
{
  "name": "SNAKE",
  "title": "Eats apples and grows",
  "version": "1.0",
  "needs": "XT, CGA",
  "license": "MIT",
  "files": ["SNAKE.COM", "SNAKE.TXT"]
}
```

3. On the page of the repository, click the gear next to **About** and add the topic `tactcraft-software`.

Within half an hour the archives of all worlds show it. For a new version just commit, they see it by themselves.

| Field | What to write |
|---|---|
| `name` | up to 8 letters and digits |
| `title` | one line in English, up to 60 characters |
| `needs` | what it runs on, up to 20 characters |
| `version`, `license` | as you like, may be left out |
| `files` | up to 32 names as in DOS: 8 letters, a dot, 3 letters. Together up to 1.44 MB |
| `folder` | when the files are not at the top, for example `build/dos` |
| `kind` | `game` or `program`, instead of `folder`. Then the ready files are in `dist` and the source is in `src`, where `repo source` finds it |

**Already in the archive of a world?** Whoever runs it finds a finished directory with `tactcraft.json` in `tactcraft/archive` of the world. It can go into a repository as it is.

**It does not appear?** Type `INFO IVAN/SNAKE`, where `SNAKE` is the name of the repository: the archive says what is wrong. The list is renewed every 15 minutes while somebody uses an archive.

## Is it safe?

Programs run only inside the computer in the game and cannot reach your real one. But **nobody checks them**: a bad program can damage files on a disk in the game. Look who the author is, and keep copies of what matters.

## What the archive remembers

- **Each archive has 16 MB of its own** for what it took from GitHub. While the version is the same, it gives its copy and does not fetch it again.
- The copy works without the internet, too.
- When it is full, what nobody has taken for the longest time goes.
- Break the archive, and its memory is empty. Programs by players of your world belong to all archives and stay.

 Settings for the owner: [for server owners](server.html).
