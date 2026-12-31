---
description: "Settings of TactCraft for server owners: load, radio range, overheating."
---
The mod is made for servers: computers run in threads of their own, players receive only what changed on a screen, and computers sleep where nobody is near.

Install the **same version** on the server and for every player.

## tactcraft-server.toml

| Setting | Default | What it does |
|---|---|---|
| `workerThreads` | 2 | threads that run the computers |
| `maxRunningComputers` | 64 | how many computers may run at once |
| `xtSpeed` | 330000 | instructions per second. Less is easier for the server |
| `atSpeed` | 1200000 | the same for a 286 |
| `speed386` | 4000000 | the same for a 386, which costs the server most |
| `overheating` | true | whether computers overheat |
| `radioMetresPerBlock` | 10 | more makes radio ranges shorter |
| `radioFadingPer1000Blocks` | 10 | extra loss with distance. 0 is pure physics and gives huge ranges |
| `telephonesLoadChunks` | true | a lifted handset keeps the exchange and its computer loaded |
| `archiveMegabytes` | 64 | disk space for programs by players in the [ender archive](archive.html), MB. Those from GitHub, in all archives together, take as much again |
| `archiveCacheMegabytes` | 16 | how much from GitHub one archive keeps, MB |
| `archiveUploads` | true | whether players may put programs into the archive |
| `archiveGithub` | true | whether it shows programs from GitHub |
| `archiveTopic` | `tactcraft-software` | the topic to look for |
| `archiveAuthors` | empty | with names from GitHub in it, only these authors are shown |
| `archiveHidden` | empty | whom to hide: an author or `author/repository` |
| `cartridgeWriting` | true | whether players can write their games on [cartridges](gamedev.html) |
| `cartridgeFiles` | false | whether cartridges can be made of `.nes` files on the server. The rights are your matter |

## tactcraft-common.toml

| Setting | Default | What it does |
|---|---|---|
| `craftableSoftware` | false | lets players **craft FreeDOS**, for worlds without villages. `/reload` after changing it |

The files are in the `config` folder of the server. Threads and radio settings take effect when the world restarts.
