<div align="center">

<img src="docs/images/logo.png" width="160" alt="">

# TactCraft

**Real computers, radio and telephones of 1981–1993 in Minecraft**

[![Build](https://github.com/ostapyrih/TactCraft/actions/workflows/build.yml/badge.svg)](https://github.com/ostapyrih/TactCraft/actions/workflows/build.yml)
![Minecraft 1.21.1](https://img.shields.io/badge/Minecraft-1.21.1-62b47a)
![NeoForge 21.1](https://img.shields.io/badge/NeoForge-21.1.268%2B-d7742f)
![Java 21](https://img.shields.io/badge/Java-21-5382a1)

**[Wiki: what goes where](https://ostapyrih.github.io/TactCraft/)** · [Download](https://github.com/ostapyrih/TactCraft/releases) · [Plan](PLAN.md) · [Assets](ASSETS.md) (both in Ukrainian)

<img src="docs/images/computers.png" width="840" alt="Two XT computers in the game, one with a colour monitor and one with a green one">

</div>

A computer in TactCraft is not a prop. The mod emulates the processor (8088, 286 or 386), memory, disks and video cards,
so the computer runs a real operating system, FreeDOS, and programs written for DOS. You build it yourself from parts of its era.
Everything else, from telephones to game consoles, works the same way: a device only connects things, and a program tells it what to do.

## What works

**Computers**
- **Building from parts:** XT, 286 and 386, each with its own cases, cards and memory. A part fits only its own socket, and the back shows the cards you put in.
- **Its own BIOS** with a boot menu, **FreeDOS** installed from floppies, MDA, CGA, EGA and VGA, mice, printers that print pictures and stickers.
- **[Graphical shells](https://ostapyrih.github.io/TactCraft/en/programs/vikna.html):** Vikna 2.1 and 3.1, Otaman Commander for an XT, and Pocket Vikna for the palmtop.
- **[Palmtop](https://ostapyrih.github.io/TactCraft/en/palmtop.html)** with DOS, memory cards and a portable floppy drive.
- **[Sound card and speakers](https://ostapyrih.github.io/TactCraft/en/sound.html)**, and **[televisions](https://ostapyrih.github.io/TactCraft/en/tv.html)** that a computer can use as its screen.

**Communication**
- **[Radio](https://ostapyrih.github.io/TactCraft/en/walkies.html):** frequencies, noise, interference, distance and terrain. Walkie-talkies, repeaters, radio modems and a jammer share one simulated spectrum.
- **[Telephones](https://ostapyrih.github.io/TactCraft/en/telephones.html):** exchanges, poles, payphones, [modems and BBS](https://ostapyrih.github.io/TactCraft/en/modem.html).
- **[Mobile networks](https://ostapyrih.github.io/TactCraft/en/mobile.html):** towers, SIM cards, calls and SMS, 1G and GSM.
- **[Networks](https://ostapyrih.github.io/TactCraft/en/network.html) and [servers](https://ostapyrih.github.io/TactCraft/en/novak.html):** Ethernet with TCP/IP, a shared drive, mail, web sites, server racks.

**Games and programs of your own**
- **[Game consoles](https://ostapyrih.github.io/TactCraft/en/console.html):** the 8-bit Simeiko on a television and two [pocket consoles](https://ostapyrih.github.io/TactCraft/en/pocket.html), each for two players.
- **[Your own games](https://ostapyrih.github.io/TactCraft/en/gamedev.html):** write them in BASIC or assembler on a computer in the game, put them on cartridges and print the stickers.
- **[Ender archive](https://ostapyrih.github.io/TactCraft/en/archive.html):** `REPO`, a small Git for DOS, shares programs through their authors' own GitHub repositories and installs them with one command.

**For servers**
- Computers are emulated in their own threads, players receive only what changed on a screen, and a computer in an unloaded chunk sleeps and later continues where it was. Consoles run on the computers of the players.
- **[Power and heat](https://ostapyrih.github.io/TactCraft/en/power.html)** with VoltCraft: consumption follows the load, and computers overheat.
- Other mods can use calls, messages and ports through the [API](https://ostapyrih.github.io/TactCraft/en/api.html).

| Building a computer | Installing FreeDOS |
|:---:|:---:|
| <img src="docs/images/case.png" width="400" alt="The case window with parts"> | <img src="docs/images/freedos.png" width="400" alt="FreeDOS setup on the screen"> |
| **The back: cards and cables** | **A 386 and a 286** |
| <img src="docs/images/ports.png" width="400" alt="Cards at the back of the case with cables in their connectors"> | <img src="docs/images/eras.png" width="400" alt="A 386 tower and a 286 with keyboards and mice"> |
| **Vikna 3.1 on a 386** | **Palmtop and a telephone as its modem** |
| <img src="docs/images/vikna3.png" width="400" alt="A menu of the graphical shell"> | <img src="docs/images/palmtop.png" width="400" alt="A palmtop joined to a mobile telephone in its charger"> |
| **Playing on the Simeiko** | **Two players with pocket consoles** |
| <img src="docs/images/step_console_play.png" width="400" alt="Snake on the television"> | <img src="docs/images/step_pocket_two.png" width="400" alt="Tennis on a pocket console joined to another one"> |
| **A cartridge with your own sticker** | **Sound card and speakers** |
| <img src="docs/images/step_label_console.png" width="400" alt="A cartridge with a drawn house in the console"> | <img src="docs/images/step_sound_play.png" width="400" alt="A computer that plays music through two speakers"> |
| **Telephone exchange run by a computer** | **Telephone lines over poles** |
| <img src="docs/images/telephones.png" width="400" alt="A computer, a telephone exchange and two telephones"> | <img src="docs/images/poles.png" width="400" alt="Telephone poles from two exchanges to a house"> |
| **Your own mobile network** | **SMS on a GSM telephone** |
| <img src="docs/images/towers.png" width="400" alt="A tower with its cabinet and the racks of the operator"> | <img src="docs/images/mobile.png" width="400" alt="A message on the screen of a mobile telephone"> |
| **Base station, repeater, analyser, jammer** | **The programmer sells software** |
| <img src="docs/images/stations.png" width="400" alt="Four radio devices on a table with antennas behind them"> | <img src="docs/images/programmer.png" width="400" alt="The programmer villager next to a software counter"> |

## Roadmap

| | Stage | State |
|---|---|---|
| 💾 | XT, 286 and 386 computers, BIOS, FreeDOS, graphical shells | ✅ done |
| ⚡ | Mains power from VoltCraft, heat, cooling, UPS | ✅ done |
| 📡 | Radio spectrum, walkie-talkies, repeaters, radio modems, analyser, jammer | ✅ done |
| 📞 | Telephones, exchanges, poles, payphones, modems and BBS | ✅ done |
| 📱 | Towers, 1G and GSM, pagers, SMS, roaming, the palmtop | ✅ done |
| 🔌 | Ethernet, TCP/IP, wireless network, servers, racks, web sites | ✅ done |
| 📚 | Ender archive with programs by players from GitHub | ✅ done |
| 📺 | Televisions, sound card and speakers | ✅ done |
| 🎮 | 8-bit console, pocket consoles, your own games, stickers | ✅ done |
| 🕹️ | 16-bit console | next |
| 🔧 | Microcontrollers | later |
| 📻 | FM radio, television stations, cassettes | some day |

This is how the radio spectrum looks in the simulation: packets, voice, a jammer, towers and WaveLAN share the same frequencies.

<img src="docs/images/spectrum.png" width="720" alt="Waterfall of the spectrum at 145 and 900 MHz">

## Installation

1. Install [NeoForge](https://neoforged.net/) 21.1.268 or a newer 21.1.x for Minecraft 1.21.1.
2. Put the jar from [Releases](https://github.com/ostapyrih/TactCraft/releases) into the `mods` folder. In multiplayer the server and every player need it.

Optional mods:

- **[VoltCraft](https://github.com/ostapyrih/VoltCraft)** supplies electricity. Without it everything runs by itself. It needs version 0.13 or newer.
- **[Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat)** carries voices over the telephone and all radios. Without it telephones ring and connect, but nobody hears anything.

This is an early version, so make a copy of your world first.

## Where to begin

The **[wiki](https://ostapyrih.github.io/TactCraft/)** explains everything step by step with pictures, in English and Ukrainian.

| I want to | Page |
|---|---|
| build my first computer and install DOS | [Your first computer](https://ostapyrih.github.io/TactCraft/en/first-computer.html) |
| buy programs from a villager | [Software](https://ostapyrih.github.io/TactCraft/en/software.html) |
| learn a dozen DOS commands | [DOS](https://ostapyrih.github.io/TactCraft/en/dos.html) |
| find out what goes where | [Cables and ports](https://ostapyrih.github.io/TactCraft/en/connections.html) |
| play on a console | [Consoles](https://ostapyrih.github.io/TactCraft/en/console.html) |
| talk by radio, no computer needed | [Walkie-talkies](https://ostapyrih.github.io/TactCraft/en/walkies.html) |
| write a program | [Programming](https://ostapyrih.github.io/TactCraft/en/programming.html) |
| set up the mod on a server | [For server owners](https://ostapyrih.github.io/TactCraft/en/server.html) |
| fix something | [Problems](https://ostapyrih.github.io/TactCraft/en/problems.html) |

Each [block and item](https://ostapyrih.github.io/TactCraft/en/items.html) and each [program](https://ostapyrih.github.io/TactCraft/en/programs.html) has a page of its own.

## Development

You need Java 21. The code has six modules:

| Module | What is in it |
|---|---|
| [`emulator`](emulator) | processor, BIOS, disks, video, ports, DOS programs. Plain Java, no Minecraft |
| [`radio`](radio) | radio: propagation, noise, interference, packets. Plain Java, no Minecraft |
| [`telephone`](telephone) | the exchange, the modem, tones and the sound of a line. Plain Java, no Minecraft |
| [`archive`](archive) | the ender archive: search, downloads and commits on GitHub. Plain Java, no Minecraft |
| [`console`](console) | the 8-bit console and both pocket consoles. Plain Java, no Minecraft |
| [`mod`](mod) | blocks, items, screens, networking, saving |

```
./gradlew test                      # tests of the plain Java modules
./gradlew :mod:runGameTestServer    # tests inside the game
./gradlew :mod:runClient            # the game with the mod; -PwithoutVoltcraft leaves VoltCraft out, -PwithVoiceChat adds voice chat
./gradlew :mod:build                # the jar, in mod/build/libs
./gradlew :emulator:benchmark       # speed of the processor
./gradlew :radio:benchmark          # load from the radio
./gradlew :radio:waterfall          # picture of the spectrum, in radio/build/waterfall.png
./gradlew :emulator:freedosFloppy   # rebuild the FreeDOS floppy (its image is in the repository)
emulator/tools/build_bios.sh        # rebuild the BIOS, needs NASM
emulator/tools/build_dos.sh         # rebuild the DOS programs and the server system, needs NASM, mtools and GCC
```

The wiki is in [`docs`](docs): one Markdown file per page in `docs/en` and `docs/uk`. GitHub Pages builds it from `main`. Run `python3 tools/wiki.py`
after changing recipes or names of items.

To release a version, change `mod_version` in `gradle.properties` and describe it in `docs/releases/<version>.md`. After a push
to `main` GitHub Actions runs the tests and publishes the release.

## License

TactCraft is released under the [MIT License](LICENSE). The parts below keep their own licenses.

## Third-party parts

- The Programming Kit floppy contains [Tinyasm](https://github.com/nanochess/tinyasm) by Oscar Toledo G., unchanged, under the BSD licence that is on the floppy too.
- The setup floppy contains programs of [FreeDOS](https://www.freedos.org/) 1.4, unchanged. It is free software, mostly under the GNU GPL; see [its licence](mod/src/main/resources/tactcraft/freedos/COPYING.txt) and [the source code of exactly these programs](emulator/tools/freedos).
- The packet driver on the Network floppy is by Crynwr and its TCP/IP programs are mTCP, both free under the GNU GPL. Licences and sources are in [`emulator/tools/network`](emulator/tools/network).
- Screen fonts come from the Debian package `console-setup` and are in the public domain.

TactCraft is not affiliated with Mojang, Microsoft or the makers of the hardware that inspired it.
