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

A computer in TactCraft is not a prop. The mod emulates an 8086 processor, memory, disks and video cards, so the
computer runs a real operating system, FreeDOS, and programs written for DOS. You build it yourself from parts of its era.

## What works

- **Building from parts:** motherboard, processor, BIOS, memory, cards, drives and power supply. Every part fits only its own socket.
- **Its own BIOS** with a boot menu (F8) and a setup screen (DEL).
- **FreeDOS** installs from a floppy onto a 20 MB hard disk.
- **Two kinds of screens:** green MDA with sharp text, and CGA in colour.
- **Real ports:** the back of the case shows the cards you put in, and each cable goes into a particular connector.
- **Radio:** frequencies, noise, interference, distance and terrain. Radio modems carry chat and files between computers.
- **Telephones:** a 24-line exchange that is only hardware. A program on a computer decides who gets connected, and you can write your own.
- **Mobile networks:** build towers, run the switching centre from a computer, hand out SIM cards. Calls and SMS go over the same simulated spectrum.
- **Programs by players:** the ender archive shares them inside a world, and with all worlds from their authors' own GitHub repositories. `REPO`, a small Git for DOS, commits to them right from a computer in the game.
- **Power, heat and sound:** consumption follows the load, computers overheat, and drives sound like what they are doing.
- **Made for servers:** emulation runs in its own threads, players receive only what changed on a screen, and a computer in an unloaded chunk sleeps and later continues where it was.

| Building a computer | Installing FreeDOS |
|:---:|:---:|
| <img src="docs/images/case.png" width="400" alt="The case window with parts"> | <img src="docs/images/freedos.png" width="400" alt="FreeDOS setup on the screen"> |
| **The back: cards and cables** | **Radio modem with an antenna mast** |
| <img src="docs/images/ports.png" width="400" alt="Cards at the back of the case with cables in their connectors"> | <img src="docs/images/radio.png" width="400" alt="A mast with an antenna next to the computers"> |
| **Telephone exchange run by a computer** | **The programmer sells software** |
| <img src="docs/images/telephones.png" width="400" alt="A computer, a telephone exchange and two telephones"> | <img src="docs/images/programmer.png" width="400" alt="The programmer villager next to a software counter"> |
| **Telephone lines over poles** | **Dot matrix printer** |
| <img src="docs/images/poles.png" width="400" alt="Telephone poles from two exchanges to a house"> | <img src="docs/images/printer.png" width="400" alt="A printer next to a computer"> |
| **Base station, repeater, analyser, jammer** | **The spectrum analyser** |
| <img src="docs/images/stations.png" width="400" alt="Four radio devices on a table with antennas behind them"> | <img src="docs/images/analyzer.png" width="400" alt="Two signals on the screen of the analyser"> |
| **A 386 and a 286** | **Vikna 3.1 on a 386** |
| <img src="docs/images/eras.png" width="400" alt="A 386 tower and a 286 with keyboards and mice"> | <img src="docs/images/vikna3.png" width="400" alt="A menu of the graphical shell"> |
| **Your own mobile network** | **SMS on a GSM telephone** |
| <img src="docs/images/towers.png" width="400" alt="A tower with its cabinet and the racks of the operator"> | <img src="docs/images/mobile.png" width="400" alt="A message on the screen of a mobile telephone"> |

## Roadmap

| | Stage | State |
|---|---|---|
| 💾 | XT computer, BIOS, FreeDOS | ✅ done |
| ⚡ | Mains power from VoltCraft, heat, cooling, UPS | ✅ done |
| 📡 | Radio spectrum, COM ports, radio modems, antennas on masts, file transfer | ✅ done |
| 📞 | Telephone exchange and telephones | ✅ done |
| ☎️ | Telephone modem, COMM and BBS | ✅ done |
| 🖨️ | Payphone, wall telephone, printer on LPT | ✅ done |
| 🪵 | Telephone poles and boxes, joined exchanges | ✅ done |
| 📝 | Programming kit and Office floppies | ✅ done |
| 🪟 | Vikna, a graphical shell for DOS | ✅ done |
| 📻 | Walkie-talkies for CB, VHF and UHF with voice | ✅ done |
| 📶 | Repeaters, base stations, spectrum analyser, jammer | ✅ done |
| 🔌 | Ethernet and TCP/IP over coaxial cable and radio | ✅ done |
| 📱 | Towers, 1G and GSM, mobile telephones, pagers, SMS | ✅ done |
| 📟 | DOS palmtop, data calls by mobile telephone, roaming, battery cabinet | ✅ done |
| 🖥️ | 286 and 386, EGA and VGA, mice, hubs, wireless network, Otaman Commander and Vikna 2.1 and 3.1 | ✅ done |
| 🗄️ | Servers: Novak NetWork, SCSI, network switch, backups on tape, terminals, switch box for monitors | ✅ done |
| 📚 | Server rack, ender archive with programs by players from GitHub | ✅ done |
| 📺 | Televisions for computers with a CGA card, with a remote control | ✅ done |
| 🔊 | Sound card and speakers: FM music, recordings, tunes of your own | ✅ done |
| 🎮 | Game consoles, cartridges, pocket consoles, your own games, stickers | ✅ done |
| 📻 | FM radio and television stations, cassettes | later |
| 🔧 | 8051 microcontrollers | later |

This is how the radio spectrum looks in the simulation: packets, voice, a jammer, towers and WaveLAN share the same frequencies.

<img src="docs/images/spectrum.png" width="720" alt="Waterfall of the spectrum at 145 and 900 MHz">

## Installation

1. Install [NeoForge](https://neoforged.net/) 21.1.268 or a newer 21.1.x for Minecraft 1.21.1.
2. Put the jar from [Releases](https://github.com/ostapyrih/TactCraft/releases) into the `mods` folder. In multiplayer the server and every player need it.

Optional mods:

- **[VoltCraft](https://github.com/ostapyrih/VoltCraft)** supplies electricity. Without it everything runs by itself. It needs version 0.8 or newer. Older ones with sockets and plugs (API 1.1) work too.
- **[Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat)** carries voices over the telephone and all radios. Without it telephones ring and connect, but nobody hears anything.

This is an early version, so make a copy of your world first.

## Your first computer

The [wiki](https://ostapyrih.github.io/TactCraft/) has the same with pictures, all recipes and a list of common problems, in English and Ukrainian.

1. Place the case, and a monitor and a keyboard on it or next to it. The keyboard has its own cord and plugs itself into the nearest computer within 3 blocks.
2. Open the case with a screwdriver and put in a motherboard, processor, BIOS, memory, video card and power supply. Floppies and a hard disk also need their controllers and drives. The MDA card works with the green monitor, CGA with the colour one.
3. Craft a video cable, click the monitor with it and then the case. It reaches 4 blocks.
4. With VoltCraft, join the computer and the monitor to a socket, each with a mains cord.
5. Buy a FreeDOS floppy from a programmer: place a **software counter** (two blank floppies above four planks) in a village, and an unemployed villager takes the job. The wandering trader sometimes has the floppy too.
6. Insert the floppy and press the power switch on the case.
7. Click the monitor or the keyboard to type, and follow the setup.

Buttons, drives and connectors light up when you point at them.

| To | Do this |
|---|---|
| Switch on or off | empty hand on the power switch |
| Insert a floppy | floppy on the drive |
| Take a floppy out | empty hand on the lever, then on the floppy that comes out |
| Plug a cable into a certain connector | point at it at the back of the case |
| Remove the video cable | screwdriver on the monitor or on the connector of the video card |
| Move the keyboard to another computer | Shift + empty hand on the keyboard, then click the case |
| Plug into the mains | mains cord of VoltCraft: click the device, then a socket |
| Pull the mains cord out | Shift + empty hand on the device |
| Connect two computers | COM cable on one case, then on the other, up to 12 blocks; each needs a COM card |
| Remove a COM cable | screwdriver on its connector at the back |
| Open the case | screwdriver |
| Leave the computer | Shift + Esc |

### Connecting computers

These programs are on the FreeDOS floppy. If your system was installed before they were added, copy them: `copy a:term.com c:\freedos`, and the same for `xfer.com` and `diskcopy.com`.

- `TERM` shows what arrives at the COM port and sends what you type. Esc leaves it.
- `XFER GET` on one computer and `XFER SEND file` on the other copy a file by cable or by radio. Damaged parts are sent again. `XFER GET C:\GAMES` puts the file into that directory, `XFER GET B:` on that drive, and `XFER GET C:\NEW.TXT` gives it another name. The receiver needs a disk it can write to; the setup floppy is protected.
- `DISKCOPY` copies a whole floppy of any size, system included. With one drive it asks you to swap floppies; with two use `DISKCOPY B:`.

**Radio modem.** On both sides:

1. Place a radio modem, plug it into the mains and connect it with a COM cable to a computer that has a COM card.
2. Put up an antenna. Higher means farther: click a mast with another mast section and it grows, and the antenna goes on top the same way.
3. Click the modem with an antenna cable, then the antenna or its mast, up to 32 blocks away.
4. Start `TERM` and press Enter; the modem answers `cmd:`. `MYCALL name` sets your call sign, `FREQ 145.5` the frequency, `CONV` starts a conversation and Ctrl+C ends it. `HELP` lists the rest.

Frequency and speed have to match on both sides. A directional antenna points where you looked when you placed it.

### Network

1. Put an **NE1000 network card** into each computer and a **BNC T-connector** on its port at the back.
2. Click one T-connector with a network cable, then the next, up to 32 blocks apart. All computers hang on one line of up to 185 blocks, and both of its ends need a **terminator**. Point at the port with an empty hand and click to see what is wrong with the line.
3. Buy the **Network** floppy from an experienced programmer of Hayloft and start `INSTALL` on it.
4. Type `NET 5` to make a computer number 5, 192.168.1.5. Each one needs its own number.

`SHARE` offers `C:\SHARE` to the others, `FTP 192.168.1.5` opens it (user and password `guest`), `CHAT` waits for a call and `CHAT 5` makes one, `PING 192.168.1.5` asks for an answer. DOS runs one program at a time, so a computer answers only while a network program is running on it. Vikna has a Network menu for all of this.

**A server.** Put FreeDOS and the **Novak NetWork** floppy on a 386, best in a server tower, and it becomes a server with users, passwords and rights. Every other computer, from an XT on, installs the Novak client, types `NOVAK` and has a shared drive `F:`. Its users write each other letters with `MAIL`, chat with `TALK` and share the printer of the server after `CAPTURE`. The server can also show a web site with a guest book, and `MOZAIKA` is the browser for it. `WEBSRV` shows pages from any other computer. It gives out addresses and names (`NET AUTO`, `MOZAIKA SHOP`), and with two disks it can keep everything on both. A tape drive writes backups, and a terminal on a serial cable replaces its monitor. `ROUTE` on a computer with two network cards joins two networks. [How to set it up](https://ostapyrih.github.io/TactCraft/en/novak.html).

**Two networks by radio.** Connect a radio modem to one computer in each network, set it to 9600 baud with `TERM` and start `GATE 1` on both. It works over a COM cable, too.

The packet driver is by Crynwr and the TCP/IP programs are mTCP, both free under the GNU GPL. Licences and sources are in [`emulator/tools/network`](emulator/tools/network).

### Telephones

1. Place a telephone exchange, plug it in and connect it with a COM cable to a computer that has a COM card.
2. Place telephones. Click each with a telephone cable, then a socket at the front of the exchange, up to 64 blocks away. For longer lines see below.
3. Buy the PBX floppy from an experienced programmer. Boot DOS, insert the floppy and start `PBX` from its drive.
4. Click a telephone to pick up, then click the holes of the dial or the buttons. Lines start with the numbers 101 to 124. Click the telephone elsewhere to hang up, or just walk away.

`HELP` in `PBX` lists its commands: numbers, forwarding, barred lines. It keeps a log of calls too. The PBX floppy is protected, so to save numbers and the log, copy `PBX.COM` to the hard disk or to a blank floppy with DOS on it.

The **wall telephone** hangs on the wall behind it. The **payphone** wants gold nuggets: lift the handset, click with a nugget, then dial. A coin pays for 120 seconds from the moment somebody answers, and unused coins come back. Being called costs nothing. Whoever placed the payphone empties its box with a screwdriver.

A 48 V battery in the exchange keeps it alive when the mains fail. Telephones need no power of their own. The screwdriver takes the cables and the battery out.

**Long lines.** A telephone cable reaches 64 blocks, but a line may be a chain of many. Stack **telephone poles**, put a **crossarm** on top, then click with telephone cables: exchange, pole, pole, telephone, one cable for each span. A crossarm carries 24 lines. Small **junction boxes** bring a line down a wall. The screwdriver takes a line off a pole or box. When a pole falls, every line on it is cut and `PBX` reports the broken ones.

**Many lines at once.** A **12-pair cable** takes twelve sockets of the exchange, 1–12 or 13–24, and ends at the top of a **distribution box**. Telephones are connected to the twelve sockets at its bottom.

**Two exchanges as one.** Connect both to one computer with two COM cards, join their backs with a **trunk cable** and start `PBX 12`. That makes 48 lines: 101 to 124 and 201 to 224. Up to 8 calls can go between the two exchanges.

A lifted telephone keeps its exchange and the computer there running when nobody is near them. Server owners can turn that off with `telephonesLoadChunks`.

**Write your own exchange.** The exchange talks in plain text lines such as `OFFHOOK 3` and `CONNECT 3 7`. The protocol is in [`exchange.txt`](emulator/src/main/dos/exchange.txt) and the source of PBX in [`pbx.asm`](emulator/src/main/dos/pbx.asm); both are also on the floppy.

### Calling computers

1. Place a **telephone modem**, plug it into the mains, connect it with a COM cable to a computer and with a telephone cable to the exchange. PBX has to run there.
2. Buy the **COMM** floppy from a programmer of Hayloft and start `COMM`. Alt+D dials a number or a name from the telephone book, Alt+A adds to the book, Alt+S and Alt+R send and receive a file (it asks where to put it), Alt+H hangs up.
3. On the other computer run COMM too and type `ATA` when it says `RING`, or let a **BBS** answer.

**Run a bulletin board.** The BBS floppy is protected, so copy it first with `DISKCOPY` to a blank one, or copy its files to the hard disk. Start `BBS` there. Callers get a name and a password, leave messages, and upload and download files. Your greeting goes into `BBS.TXT`, files into the `FILES` directory. L logs you in at the computer itself.

The modem obeys the usual Hayes commands, so other DOS terminal programs that use a COM port at 9600 baud should work as well. They are listed in [`modem.txt`](emulator/src/main/dos/modem.txt), and the sources of [COMM](emulator/src/main/dos/comm.asm) and [BBS](emulator/src/main/dos/bbs.asm) are on their floppies.

### Mobile telephones

1. Place the **switching centre**, the **subscriber register** and a **base station cabinet** and join the centre with the other two by trunk cables. The cabinet needs a three-phase socket, a carrier module and a cell antenna on a mast, connected with a coaxial cable.
2. Connect COM1 of a computer to the centre and COM2 to the register. Buy the **Operator** floppy from a programmer of Sota Telecom, copy it to the hard disk and leave `MSC` running.
3. Click the register with a SIM card, take the card into the other hand and sneak and use a GSM telephone. Telephones of the first generation and pagers are clicked on the register themselves.
4. Use the telephone, switch it on with the green button and dial.

A telephone in its charger works as a modem for a computer at the **data cable**, and the **palmtop** is a DOS computer that fits into a pocket. **Memory cards**, a **portable floppy drive** and the drives of another computer over a serial cable bring programs to it. Together they send files and messages from anywhere with coverage. Two operators can agree on roaming, and a battery cabinet keeps a tower on when the mains fail.

Neighbouring towers need different carriers (`CHAN` on the COM port of the cabinet). Microwave dishes carry the trunk where no cable can go. With a trunk to the telephone exchange, mobiles and landlines call each other. The [wiki](https://ostapyrih.github.io/TactCraft/en/mobile.html) has all the details.

### Talking by radio

**Walkie-talkies.** Voices need [Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat) on the server and for each player.

1. Sneak and use the radio to open its settings, switch it on with the lamps and choose a channel. Everybody who wants to talk needs the same kind of radio and the same channel.
2. Hold the use key to talk and let go to listen. If your voice chat is set to push to talk, hold its key, too.
3. The signal fades with distance, hills and walls, and two who talk at once on one channel disturb each other. Squelch 0 lets you hear the noise of a weak signal.
4. An empty battery fills up in a charger in about 15 minutes. You also hear a radio that is switched on elsewhere in your inventory.

| Radio | Band | Channels |
|---|---|---|
| CB | 27 MHz, AM | 40 |
| VHF | 144 to 146 MHz, FM, shared with radio modems | 81 |
| UHF | 430 to 440 MHz, FM | 401 |

**Base station.** A radio for the table with 25 W on VHF and UHF, 4 W on CB. Plug it in and connect an antenna with a coaxial cable, up to 32 blocks. Sneak and use it for its panel: the green lamp is the power, the red one changes the band. Hold the use key on it to talk. Everybody within 16 blocks hears it. A **wire antenna** is for CB, whips and Yagis are for VHF and UHF.

**Repeater.** It hears a weak radio and sends it on with 25 W, so put it on a hill or a mast.

1. Plug it in and connect two antennas: the first one receives, the second one sends.
2. It sends on 145.600 MHz and listens on 145.000 MHz. Set your radio to 145.600 and press the middle lamp of its panel, so that the frequency shows `R`. Those who only listen do not need the lamp.
3. To change it, connect a computer with a COM cable and start `TERM`. `FREQ 438.65` moves it, `SQL` and `TOT` set the squelch and the longest transmission, `HELP` lists the rest.

It goes on working when nobody is near.

**Spectrum analyser.** It shows who is on the air and how strong. The wheel changes the width, dragging moves it, and the mouse reads the frequency and the level. With a Yagi you can find where a signal comes from: turn the antenna and look where it is strongest. On a COM port `SCAN` and `PEAK` give the numbers to your programs.

**Jammer.** Use switches it on and off, sneak and use opens its panel. On one channel it covers everything nearby, over 1 MHz it is weaker everywhere. The analyser shows it.

### Printing

Put an LPT card into a computer, place a **dot matrix printer** within 4 blocks, plug it in and join the two with a printer cable. Click the printer with a pack of printer paper. DOS prints with `COPY file LPT1` or `ECHO text>LPT1`. Click the printer with an empty hand to tear the sheets off, and use the printout to read it. `PAINT` prints pictures, in colour with a colour ribbon, and `LABEL` prints stickers that you put on your game cartridges.

### Power

With VoltCraft every device needs a mains cord to a socket up to 3 blocks away. Craft it, click the device with it, then the socket. Modems and chargers take the thin cord or the earthed one, everything else only the **earthed** one. Sneak and click with an empty hand to get the cord back. Before VoltCraft 0.8 devices came with their cords. When the power fails, memory is lost and disks stay.

The 63 W power supply runs two floppy drives; a hard disk needs the 130 W one. Tooltips show what each part takes. Consumption
follows the load and peaks while the hard disk spins up. A UPS goes into the case like any other part and keeps an XT running for about 13 minutes.

### Write programs and texts

- The **Programming Kit** floppy from a programmer of Borshland has an editor, the assembler [Tinyasm](https://github.com/nanochess/tinyasm), and examples: the smallest program, a game, and `SWITCH`, which runs a telephone exchange. Copy it to the hard disk, then `EDIT HELLO.ASM` and `BUILD HELLO`. Its `README.TXT` and `PC.TXT` tell the rest.
- The **Office** floppy from MidSoft has the same editor and two forms to fill in. F1 shows the keys, F7 prints.
- **Shells** show disks, folders and programs, and copy, move and delete files. They only start other programs, which come on their own floppies. `INSTALL` copies them to the hard disk, `INSTALL AUTO` also starts them with the computer.
  - **Otaman Commander** for an XT: two folders side by side, run with F1 to F10.
  - **Vikna 2.1** for a 286 and **Vikna 3.1** for a 386 with VGA: pictures, menus and a mouse. Start `MOUSE` before them.
  - Programs with windows for Vikna: `VPBX`, `VMSC`, `VCOMM` and `VBBS` are on the same floppies as those for DOS and share their settings. The **Entertainment Pack** has a notepad, painting, solitaire and more, **Vikna for Workgroups** shows the other computers of a network.

### Heat

The case window shows temperature and consumption. Above 55 °C memory starts to fail, and at 70 °C the computer switches off.
Don't wall a case in, don't pack many computers together in a desert, and don't expect one to last long in the Nether. A case fan nearly halves the heating.

## Development

You need Java 21. The code has four modules:

| Module | What is in it |
|---|---|
| [`emulator`](emulator) | processor, BIOS, disks, video, ports, DOS programs. Plain Java, no Minecraft |
| [`radio`](radio) | radio: propagation, noise, interference, packets. Plain Java, no Minecraft |
| [`telephone`](telephone) | the exchange, the modem, tones and the sound of a line. Plain Java, no Minecraft |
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
- Screen fonts come from the Debian package `console-setup` and are in the public domain.

TactCraft is not affiliated with Mojang, Microsoft or the makers of the hardware that inspired it.
