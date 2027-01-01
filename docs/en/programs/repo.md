---
heading: "REPO"
description: "Installs programs of other players from the ender archive and puts yours on GitHub, right from a computer in the game."
floppies: [dev, comm]
run: "repo install cave"
with: [ender_archive]
guides: [archive, programming]
programs: [build, edit, comm, net]
---

You need an {% include i.html id="ender_archive" %}. To publish something of your own you also need a free account on [GitHub](https://github.com).

## Take somebody's program

| Command | What it does |
|---|---|
| `repo list`, `repo list snake` | all programs, or those with a word in the name or description. `repo list \| more` stops at each page |
| `repo games` | only games for consoles |
| `repo install cave` | makes the program ready to run |
| `repo source cave` | takes its source, to read and change |

**Where `INSTALL` puts it:**

| What | Where | How to start it |
|---|---|---|
| a program for computers | `C:\CAVE` | type `cave` in any directory. Vikna gets an icon |
| a game for a console | `C:\GAMES` | `try cave` plays it on a developer cartridge, `burn cave` writes a chip |

- A newer version: install it again.
- Without a hard disk it goes to the floppy you are on.
- `SOURCE` makes the directory `CAVE` where you are and goes there. `GAME` opens a game, `edit cave.bas` a program.
- Several programs with one name? Say whose: `repo install ivan/cave`.

## Publish your own

| Command | What happens |
|---|---|
| `repo login` | once. The game shows a code, and you type it on the page of GitHub. After that the game knows you, on every computer of the world |
| `repo new snake` | asks whether it is a game or a program, makes the directory `SNAKE`, a public repository and a small program to begin with |
| `edit snake.bas` | write yours |
| `repo build` | makes `SNAKE.COM`, or `SNAKE.NES` for the console |
| `repo commit "First"` | builds what has changed and sends all files |

Within half an hour the archives of all worlds show the program. You have a directory `SNAKE` with files already? Go there first: `REPO NEW` deletes nothing.

A game for the console is easier to publish from the menu {% include p.html id="game" %}: the key <kbd>S</kbd> does everything.

Building needs {% include p.html id="basic" %} or `TINYASM` from the Programming floppy, for a game {% include p.html id="gbasic" %} or {% include p.html id="asm65" %} from the Game kit. When the program has a mistake, nothing goes to GitHub.

## What goes where

On the computer all files are together in one directory. On GitHub `REPO` sorts them into two folders by itself:

| Folder | What is in it | Who takes it |
|---|---|---|
| `src` | `.BAS`, `.ASM`, `.INC`, pictures and music of a game, `BUILD.BAT` | `repo source` |
| `dist` | `.COM`, `.NES`, `.TXT` and everything else | `repo install` |

- **Building takes more?** Put a `BUILD.BAT` of yours into the directory.
- **You need an installer of your own?** Add `INSTALL.BAT`. After installing, `REPO` asks the player whether to run it.

## Later

| Command | What it does |
|---|---|
| `repo status` | what has changed in the directory |
| `repo commit "Faster"` | a new version with all changes |
| `repo pull` | takes what is newer on GitHub, for example from your real computer |
| `repo log` | the last versions |
| `repo logout` | deletes the key |

When a file has changed both here and on GitHub, `PULL` asks which one to keep. `COMMIT` never overwrites anything newer: `PULL` first.

## The window with yes and no

![A window of the game asks whether to send files to GitHub](../../images/repo.png)

The game itself asks before a login, a new repository and every commit. **You have not just typed a `REPO` command? Click No.**

- **Your key for GitHub** is only on your real computer, in the file `.tactcraft/github.json` of your home directory. The server never sees it. Give that file to nobody.
- **GitHub wants you to install the app TactCraft?** Choose **Only select repositories**: then it sees those and the ones that it made itself. You can take the access back in the settings of GitHub.
- **Everything is public.** Keep nothing secret in the directory.

## All programs in a window

In Vikna open the icon **GitHub** and click **All programs**.

| Key | What it does |
|---|---|
| arrows, <kbd>PgUp</kbd>, <kbd>PgDn</kbd>, <kbd>Home</kbd>, <kbd>End</kbd> | move through the list |
| <kbd>Alt</kbd>+<kbd>F</kbd> | looks for a word |
| <kbd>Enter</kbd> or a double click | installs it |
| <kbd>Alt</kbd>+<kbd>S</kbd> | takes its source, after asking for a folder |

## Where the archive is

`REPO` always goes **through an ender archive** and does not work without one. `repo login` says how it got there, for example `Ender archive: by radio.`

| Connected by | What to do |
|---|---|
| network, with `NET` running | nothing, `REPO` finds it |
| a cable or a radio modem at COM1 | nothing. Radio needs [two modems](../archive.html#by-radio) |
| anything else | `set archive=COM2` or `set archive=2.250` |
| telephone | call with `COMM`, leave with <kbd>Alt</kbd>+<kbd>X</kbd>, the call goes on, and start `REPO` |

Big files take long by radio and telephone.

A directory has up to 32 files, together up to 1.44 MB, with names as in DOS. Do not delete `REPO.DAT`: it remembers the last version. Vikna has `VREPO` with buttons.
