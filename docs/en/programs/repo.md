---
heading: "REPO"
description: "A small Git: puts your program on GitHub right from a computer in the game, for all worlds."
floppies: [dev, comm]
run: "repo status"
with: [ender_archive]
guides: [archive, programming]
programs: [build, edit, comm, net]
---

You need an {% include i.html id="ender_archive" %} and a free account on [GitHub](https://github.com).

## The first time

| Command | What happens |
|---|---|
| `md c:\snake`, `cd c:\snake` | each program has a directory of its own, put its files there |
| `repo login` | once. The game shows a code, and you type it on the page of GitHub. After that the game knows you, on every computer of the world |
| `repo new snake` | makes a public repository |
| `repo commit "First"` | sends all files |

Within half an hour the archives of all worlds show the program.

## Later

| Command | What it does |
|---|---|
| `repo status` | what has changed in the directory |
| `repo commit "Faster"` | a new version with all changes |
| `repo pull` | takes what is newer on GitHub, for example from your real computer |
| `repo list`, `repo list snake` | all programs, or those with a word in the name or description. `repo list \| more` stops at each page |
| `repo games` | only games for the console |
| `repo get cave` | a copy of a program, in an empty directory. When there are several: `repo get ivan/cave` |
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
| <kbd>Enter</kbd> or a double click | takes it, after asking for a folder |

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
