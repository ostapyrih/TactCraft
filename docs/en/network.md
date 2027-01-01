---
description: "Ethernet in TactCraft: cards, coaxial cable, shared files, chat and a bridge by radio."
---
Computers on one cable can see each other: take files from one another and chat.

{% include chain.html c="bnc_terminator||pc_case_xt|network_coax_cable:32|pc_case_xt|network_coax_cable:32|pc_case_xt||bnc_terminator" %}

![One computer asks another with PING](../images/network.png)

## Lay the cable

1. Put a {% include i.html id="card_ne1000" text="network card" %} into each computer.
2. Put a {% include i.html id="bnc_tee" text="T-connector" %} on its port at the back.
3. Click one T-connector with a {% include i.html id="network_coax_cable" text="network cable" %}, then the next. One cable reaches **32 blocks**.
4. On the first and the last computer close the free side of the T with a {% include i.html id="bnc_terminator" text="terminator" %}.
5. Click the port with an **empty hand**. It should say that the line works.

The line is a **chain** without rings or branches: up to 185 blocks and 30 computers. If one terminator is missing, the whole network is silent. The screwdriver takes everything off.

{% include steps.html a="net_tee|The T-connector goes on the port of the card;net_cable_first|The cable: the first computer;net_cable_second|Then the second;net_terminator|A terminator on the free side, at both ends" %}

{% include steps.html a="net_works|An empty hand: the line works" %}

> The antenna cable does not fit here, it is a different coax.
{: .warn}

## Through a hub

{% include chain.html c="pc_case_at|network_utp_cable:100|network_hub|network_utp_cable:100|pc_case_tower" %}

![A hub with cables from two computers](../images/hub.png)

{% include i.html id="card_ne2000" %} for the 286 and the 386 also has a socket for **twisted pair**. T-pieces and terminators are not needed then:

1. Place {% include i.html id="network_hub" %} and, with VoltCraft, plug it in through an [adapter for 12 V](power.html#small-devices-and-adapters).
2. Click the card with {% include i.html id="network_utp_cable" text="twisted pair" %}, then the hub. A cable reaches **100 blocks**.

{% include steps.html a="net_utp_card|Twisted pair: the card first;net_utp_hub|Then any socket of the hub" %}

{% include steps.html a="net_hub_works|Green lamps: both computers are connected" %}

When one cable breaks, the others keep working. Hubs can be joined, at most **four** in a row and without loops. A hub also has a port for coaxial cable, which joins an old line to a new one.

## A switch, for a big network

{% include i.html id="network_switch" %} is connected like a hub, but it sends data only where they belong, and every socket has its own 10 Mbit.

- **A spare cable.** Lay two ways between switches: the second takes over when the first one breaks.
- **Longer lines.** The rule of four hubs in a row starts anew at a switch.
- **You see what goes where.** Click a socket with an empty hand to see how much went through it.

It does **not** make one computer faster: DOS takes about 7 KB a second from a server, and a hub carries more than 1000. For a house or a shop a hub is enough.

## Without cables

{% include i.html id="card_wavelan" %} joins computers by radio at 915 MHz. Just put a card into each; with its own little antenna it reaches about 470 blocks on a plain and 60 in the mountains. Distance and walls make the signal weaker; a click on the card with an empty hand says whether it hears anybody. Radios and a jammer can disturb it.

**An antenna on a mast reaches farther.** The bracket of the card has a socket: click it with {% include i.html id="coax_cable" text="antenna cable" %}, then the antenna, up to 32 blocks away. It takes the antennas of mobile phone towers:

| Antenna at both ends | Plain, blocks | Mountains, blocks |
|---|---|---|
| its own, on the card | 470 | 60 |
| {% include i.html id="cell_antenna_omni" %} 10 blocks up | 1200 | 160 |
| {% include i.html id="cell_antenna_omni" %} 25 blocks up | 1100 | 500 |
| {% include i.html id="cell_antenna_sector" %} 25 blocks up | 1700 | 590 |

The sector antenna works only forwards, so turn the two to each other. Antennas for walkie-talkies are cut for other frequencies and hear almost nothing at 915 MHz. To take the cable off, click the socket with a screwdriver.

The commands are the same for all cards: `NET` finds out which one there is.

## Start the network

1. Buy the {% include i.html id="floppy_360k_net" text="Network floppy" %} from a programmer of Hayloft, level 3.
2. Put it into A:, type `A:` and then `INSTALL`.
3. Take it out, type `C:` and `NET 5`. The computer becomes number 5 with the address `192.168.1.5`.

Each computer needs **its own number** from 1 to 254. `NET` warns when somebody has it already. From then on `NET` is enough, it remembers the number. To start the network with the computer, add the line `CALL NET` to `C:\FDAUTO.BAT`.

If a Novak server [gives out addresses](novak.html#names-and-addresses), type `NET AUTO` and never mind the number.

**Without a hard disk** copy the floppy with `DISKCOPY` and run `NET 5` from the copy: the original is write-protected.

## What you can do

| Command | What it does |
|---|---|
| `SHARE` | offers the directory `C:\SHARE` to everybody |
| `FTP 192.168.1.5` | opens the files of computer 5. User `guest`, password `guest` |
| `MOZAIKA 5` | shows the [web site](sites.html) of computer 5 |
| `WEBSRV` | shows the pages in `C:\WEB` to everybody |
| `CHAT` | waits for a call |
| `CHAT 5` | calls computer 5. <kbd>Alt</kbd> + <kbd>X</kbd> ends it |
| `NET TEST 5` | looks where the network is broken, and asks whether computer 5 answers |
| `PING 192.168.1.5` | only asks whether it answers |

`FTP` knows `DIR`, `CD`, `GET file`, `PUT file` and `QUIT`.

> DOS runs one program at a time. A computer answers others **only while** `SHARE`, `CHAT` or another network program is running on it. For shared files leave one computer with `SHARE` running.
{: .warn}

## Not working? NET TEST

`NET TEST` checks one thing after the other and says where it stops:

| Line | What it tells |
|---|---|
| `Card` | whether there is a network card |
| `Cable` | whether anything reaches the others |
| `Address` | whether the computer has a number that nobody else uses |
| `Router` | whether the router answers, if there is one |
| `Names` | whether the server for names works |

With a number or a name, as in `NET TEST 7`, it also asks the one you want. **It notices somebody with the same number only while a network program runs there**: DOS alone does not answer.

{% include steps.html a="net_test|All is well: computer 5 has answered" %}

## With Vikna

[Vikna](software.html#shells) has all this in its **Network** menu and asks for a number, a name or `AUTO`. An empty field means the same as last time. `Test the network` does what `NET TEST` does. After `Start network` it closes for a moment and opens again: that is how the driver gets loaded. Without a network card and without a radio modem Vikna says so. Whether a cable is connected the driver does not know, just like a real one: try `Test the network`, or click the port with an empty hand.

**Vikna for Workgroups** ({% include i.html id="floppy_1200k_workgroups" %}) shows the other computers as icons:

1. Install it with `INSTALL` and turn the network on with `Start network`.
2. Open **Workgroups** on every computer. They see each other after a few seconds.
3. Type a message and press <kbd>Enter</kbd>: everybody gets it. Click a computer to write only to that one.
4. Two clicks on a computer show the files in its `C:\SHARE`, which you can copy.

![Workgroups](../images/workgroups.png)

A computer is there only while Workgroups is open on it. Computers without Vikna do not appear: they have `SHARE`, `FTP` and `CHAT`.

## Two networks and a router

{% include chain.html c="network_switch|network_utp_cable:100|pc_case_at|network_utp_cable:100|network_hub" %}

Two shops, each with its own network? A computer with **two network cards** joins them without mixing them: each has its own numbers from 1 to 254.

1. Network 1 has the usual numbers: `NET 5`. In network 2 write its number in front: `NET 2.5` is computer 5 in network 2.
2. On the computer with two cards type `ROUTE 1.1 2.1`: it is the first one in both.
3. Done. From network 1 open `MOZAIKA 2.5`, and from network 2 `MOZAIKA 1.5`.

Web sites, `FTP`, `CHAT` and `PING` go through a router. **Drive `F:`, `TALK` and Workgroups stay in their own network.** The computer with `ROUTE` does nothing else; an old XT will do. One of the cards may be a WaveLAN.

One router knows up to 256 networks, and a line like `10.3.0.0/16` covers a whole city. How to write the table in a file: {% include p.html id="route" %}. {% include p.html id="tracert" %} shows where the way ends.

## A computer without a card: by radio modem

{% include chain.html c="palmtop_dos|serial_cable:12|radio_modem" %}

A palmtop has no room for a card, but it has COM1. It needs an **access point**: a computer in your network that runs `GATE`. The cheapest XT will do, but it cannot do anything else meanwhile.

**The access point, once:**

1. Put a network card into an XT and connect a [radio modem](files.html) to COM1.
2. Type `BAUD 9600` in `TERM`.
3. Add two lines to `C:\FDAUTO.BAT`: `CALL NET` and `GATE 1`. Start the network once yourself, for example with `net 5`.

**The palmtop, or a computer without a card:**

1. Install the {% include i.html id="floppy_360k_net" text="Network floppy" %} on it. A palmtop takes the {% include i.html id="floppy_720k_net" text="3.5-inch one" %} from a [portable drive](palmtop.html#portable-floppy-drive).
2. Connect a radio modem and type `BAUD 9600` there, too. The frequency must be the same as well.
3. Type `net 12`, or choose **Start network** in Vikna. It should say `A GATE answers`.

Then everything works as with a card: pages, `CHAT`, `FTP`, drive `F:` of a [Novak server](novak.html). Several computers can use one access point, but they share its speed of up to 1 KB per second.

- **Without radio** a COM cable from the computer to the access point will do, for that one only.
- **The network keeps the port.** Type `netcom stop` before you connect something else to it.
- **Two computers without cards** hear each other even without an access point, if they use the same frequency and speed. Never mind `No GATE answers yet` then. Joined by a COM cable? First type `netcom 1` on both, then `net` with a number.

## Two networks by radio

{% include chain.html c="pc_case_xt|serial_cable:12|radio_modem|coax_cable:32|antenna_yagi" %}

1. In each network connect a [radio modem](files.html) with an antenna to one computer.
2. Type `BAUD 9600` in `TERM` on both.
3. On both start `NET` with its number and then `GATE 1`, where 1 is the COM port. In Vikna and Otaman Commander it is **Join two networks**.

Now it is one network, not two as with `ROUTE`, so no number may be used twice in the two. <kbd>Esc</kbd> stops the bridge. Radio is much slower than the cable, so big files take long. A COM cable works instead of the radio, too.

> Do not join the same two networks twice: messages would go round in circles.
{: .warn}
