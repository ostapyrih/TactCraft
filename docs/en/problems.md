---
description: "A computer, radio or telephone of TactCraft does not work: causes and cures."
---
Find your message or problem. The search at the top looks here too.

## The computer does not start

| What you see | What to do |
|---|---|
| No power supply, motherboard, processor or BIOS chip | put that part in, [here is the list](parts.html) |
| Beep! No memory | add {% include i.html id="ram_256k" %} |
| Beep! No video card | add {% include i.html id="card_mda" %} or {% include i.html id="card_cga" %} |
| Beep! Two video cards conflict | leave one |
| The parts need more than the power supply gives | use {% include i.html id="psu_xt_130w" %}; a 286 and a 386 have their own, [see here](newer-computers.html#three-generations) |
| No mains power | click the case with a [mains cord](power.html), then a socket. Check that the socket has 230 V |
| Too hot | let it cool down and [see why](power.html#heat) |
| Too many computers are running on this server | the [owner of the server](server.html) sets the limit |

## The screen is dark

- **Not connected:** it needs a {% include i.html id="video_cable" %}.
- **The monitor is switched off:** it has a power button of its own under the screen. Point at it and you see **Power**.
- **The monitor has no power:** it needs a mains cord of its own, apart from the computer.
- **The cord does not fit:** a computer and a monitor need the **earthed** cord and refuse the thin one.
- **The monitor does not understand the video card:** green works only with MDA, colour only with CGA, EGA with EGA and VGA with VGA.

## Disks and floppies

| What you see | What to do |
|---|---|
| `No operating system found` | insert the FreeDOS floppy, and the computer starts from it by itself |
| `This floppy has programs on it, but no system` | this floppy cannot start a computer, which goes on with the hard disk. Even Vikna is only a shell: [install FreeDOS](first-computer.html) first, then type `INSTALL` |
| The floppy does not go in | there is another one in the drive, press its lever first |
| No drive `A:` or `D:` on a palmtop | `A:` is the memory card, `D:` the portable floppy drive. That drive needs four charged cells, see [Palmtop](palmtop.html) |
| Floppy drive needs a controller card | add {% include i.html id="card_floppy_xt" %} |
| Hard disk needs an MFM card | add {% include i.html id="card_mfm_xt" %} |
| `Write protect error` | floppies with programs are protected. Write to disk C: or to a blank floppy |
| A blank floppy cannot be read | format it first: `FORMAT A:` |
| `Bad command or file name` | no such program in this directory or on this disk. `DIR` shows what is there |

## Typing does nothing

- **No keyboard connected:** Shift + use with an empty hand on it, then click the case.
- **The program hangs:** next to the screen there are **Ctrl+Alt+Del**, **Reset** and **Power**. There is a **Reset** button at the front of the case, too.

## The mouse does not move

1. Is it connected? <kbd>Shift</kbd> + empty hand on the mouse, then click the case.
2. Is `MOUSE` running? It should say that it found one.
3. Have you clicked the screen? Only then does the mouse control the computer.

`Vikna 2.1 needs a 286` on an XT: that one has [Otaman Commander](software.html#shells).

## The COM port is silent

1. Is there a {% include i.html id="card_serial" %} in the computer? Two computers need one each.
2. Is it the right port? `TERM` opens COM1, `TERM 2` opens COM2.
3. Is the device plugged in?
4. Press <kbd>Enter</kbd> for a radio modem: it should answer `cmd:`.

`COPY COM1 file` hangs because of a bug in FreeDOS itself. Use [`XFER`](files.html) for files.

## The network is silent

Click the port of the network card with an **empty hand**: the game tells you the state of the line.

| What you see | What to do |
|---|---|
| No cable | join the card to a hub with {% include i.html id="network_utp_cable" text="twisted pair" %}, or use a T-connector |
| No T-connector | put a {% include i.html id="bnc_tee" text="T-connector" %} on the port of the card |
| A terminator is missing | both ends of the whole line need a {% include i.html id="bnc_terminator" text="terminator" %} |
| The cable forms a ring | take one cable off with a screwdriver and add two terminators |
| The line works, but nobody answers `PING` | `SHARE` or `CHAT` has to run on the other computer. All numbers must differ |
| You cannot tell where it is broken | `NET TEST` checks the card, the cable, the number, the router and the names |
| `Start the network first` | type `NET` and a number, for example `NET 5` |
| Write protection at `NET 5` | run `INSTALL` to disk C: or use a copy of the floppy |

## The radio hears nothing

1. **Frequency and speed** have to match on both sides.
2. Is an **antenna** connected? Without one it is heard only in the next room.
3. A **higher antenna** reaches farther. Hills and walls are in the way.
4. **The right antenna:** {% include i.html id="antenna_wire" text="wire" %} for CB, whip and beam for VHF and UHF.
5. **Walkie-talkies:** the same band and channel, squelch not above 1 or 2.
6. Talking through a repeater? The radio has to show `R`.
7. Look with the [analyser](spectrum.html) whether somebody jams the channel.

## The telephone is silent

| What you hear or see | What to do |
|---|---|
| Silence, no dial tone | the cable does not reach an exchange, or the exchange has no power |
| “The exchange works, but nothing controls it” | connect a computer by COM and start [`PBX`](telephones.html) |
| `LINE 5 BROKEN` in PBX | a pole or box on line 5 is gone |
| Connected, but no voice | Simple Voice Chat is needed on the server and by both players |
| The payphone does not call | lift the handset, insert a gold nugget, and only then dial |

## A program is not like in the wiki

After an update of the mod the programs on your disk stay old. Take a new floppy and [install it again](software.html#moving-a-program-to-the-hard-disk).

## Mobile telephone, server, site, archive

They have advice of their own:

- [The telephone has no signal](mobile.html#no-signal)
- [The server or drive F: does not answer](novak.html#not-working)
- [A site does not open](sites.html#not-working)
- [A program is not in the archive](archive.html#give-a-program-to-all-worlds)
- [The palmtop does not see a drive](palmtop.html#palmtop)

Still stuck? [Write on GitHub](https://github.com/ostapyrih/TactCraft/issues) what you did and what you saw, best with a screenshot.
