---
description: "The DOS palmtop of TactCraft, and a mobile telephone at the serial port of a computer."
---
## Palmtop

The {% include i.html id="palmtop_dos" %} is a real DOS computer that you carry with you. The display, the keyboard, a 2 MB disk, a battery and COM1 are built in.

![A palmtop and a telephone in its cradle](../images/palmtop.png)

1. Put it on a block and click it with an empty hand: the lid opens and DOS starts by itself.
2. **Power**, at the right of the screen, puts it to sleep.
3. <kbd>Shift</kbd> **+ use** with an empty hand takes it along.

**Nothing is lost:** a program that was running waits until you switch it on again, also in your pocket.

| Question | Answer |
|---|---|
| Battery | two rechargeable AA cells, enough for a few hours of work |
| Charging | plug it in with a [flat cord](power.html). It does not fit into the charger |
| It has no floppy drive | send files over a COM cable: `XFER` is on its disk, see [Computer to computer](files.html) |
| You need `COMM` or `EDIT` | bring them from an ordinary computer in the same way |

## A telephone as a modem

{% include chain.html c="palmtop_dos|phone_data_cable:12|phone_charger" %}

1. Click the charger with the {% include i.html id="phone_data_cable" text="data cable" %}, then the palmtop or an ordinary computer with a COM port.
2. Put a telephone into the charger. It must be **on**, have a number and be in a [mobile network](mobile.html).
3. Start `TERM` and type `AT`. The telephone answers `OK`.

`COMM`, `XFER` and `BBS` now work with it as with an [ordinary modem](modem.html). GSM carries 9600 bit/s, 1G telephones only 1200. The other end is a modem at a telephone line, or another telephone in a charger.

| Command | What it does |
|---|---|
| `ATDT5002` | calls a modem |
| `AT+CSQ` | strength of the signal, 0 to 31 |
| `AT+COPS?` | name of the network |
| `AT+CBC` | charge of the battery |
| `AT+CMGL` | all messages |
| `AT+CMGR=1`, `AT+CMGD=1` | reads one, deletes one |
| `AT+CMGS="5002"` | writes an SMS: type the text after the `>` sign and press <kbd>Ctrl</kbd>+<kbd>Z</kbd> |

When a message comes, the telephone says `+CMTI` by itself. That is enough for a bot or an alarm of your own. All commands are in `MOBILE.TXT` on the COMM floppy.
