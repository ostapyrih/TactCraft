---
description: "Connecting two TactCraft computers by cable or radio modem, and sending a file."
---
There are three ways: a cable nearby, radio far away, and the [telephone modem](modem.html) where there is an exchange. And you can always carry a floppy.

## By cable

{% include chain.html c="pc_case_xt|serial_cable:12|pc_case_xt" %}

1. Put a {% include i.html id="card_serial" %} into both computers.
2. Click one case with a {% include i.html id="serial_cable" text="COM cable" %}, then the other.

## By radio

{% include chain.html c="pc_case_xt|serial_cable:12|radio_modem|coax_cable:32|antenna_yagi" %}

Do this **on both sides**:

1. Serial card into the computer, {% include i.html id="radio_modem" %} into a socket, a COM cable between them.
2. Put up a {% include i.html id="mast_section" text="mast" %} with an antenna on top. Click the mast with another section and it grows. Higher means farther.
3. Click the modem with an {% include i.html id="coax_cable" text="antenna cable" %}, then the antenna or the mast.
4. Start `TERM` and press <kbd>Enter</kbd>. The modem answers `cmd:`.
5. Give it a call sign, such as `MYCALL BASE`. Everybody needs the same frequency; at first it is 144.800.

| Antenna | When |
|---|---|
| {% include i.html id="antenna_whip" %} | in all directions |
| {% include i.html id="antenna_yagi" %} | far in one direction. It points where you looked when you placed it |

| Command of the modem | What it does |
|---|---|
| `MYCALL BASE` | your call sign |
| `FREQ 145.5` | frequency from 144 to 146 |
| `BAUD 9600` | faster, but needs a better signal. The same on both sides |
| `CONV` | starts a conversation, <kbd>Ctrl</kbd> + <kbd>C</kbd> ends it |
| `HELP` | the other commands |

![An antenna on a mast](../images/radio.png)

## Chatting

Start `TERM` on both. What you type here appears there. Tell a radio modem `CONV` first. <kbd>Esc</kbd> leaves.

## Sending a file

First on the computer that **receives**, then on the one that **sends**:

| Who | Command |
|---|---|
| receives | `xfer get` |
| sends | `xfer send letter.txt` |

| Where to put it | Command |
|---|---|
| into a directory | `xfer get c:\games` |
| on floppy B: | `xfer get b:` |
| under another name | `xfer get c:\new.txt` |
| from COM2 | `xfer get c:\games 2` |

Damaged parts are sent again without asking you.
