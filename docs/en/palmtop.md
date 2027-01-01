---
description: "The DOS palmtop of TactCraft, and a mobile telephone at the serial port of a computer."
---
## Palmtop

The {% include i.html id="palmtop_dos" %} is a real DOS computer that you carry with you. The display, the keyboard, a 2 MB disk, a battery and COM1 are built in.

![A palmtop and a telephone in its cradle](../images/palmtop.png)

1. Put it on a block and click it with an empty hand: the lid opens, and FreeDOS appears in a moment with `C:\>`.
2. **Power**, at the right of the screen, puts it to sleep.
3. <kbd>Shift</kbd> **+ use** with an empty hand takes it along.

**Nothing is lost:** a program that was running waits until you switch it on again, also in your pocket.

| Question | Answer |
|---|---|
| Battery | built in, enough for about **2 hours** of play. The command `BATTERY` tells how much is left |
| Charging | from an [adapter for 12 V](#charging), about **2 hours**. It does not fit into the charger |
| How to bring programs | on a [memory card](#memory-cards), with the [portable floppy drive](#portable-floppy-drive) or [by cable from another computer](#the-drives-of-another-computer) |
| Network | [by radio modem](network.html#a-computer-without-a-card-by-radio-modem) at COM1: chat, pages, the drive of a server |

**Which drive is which:**

| Drive | What it is |
|---|---|
| `A:` | the [memory card](#memory-cards) |
| `C:` | its own disk, which starts DOS |
| `D:` | the [portable floppy drive](#portable-floppy-drive) or the [disk of another computer](#the-drives-of-another-computer) |

## Pocket Vikna

A new palmtop has FreeDOS alone. Windows are sold separately: a MidSoft programmer of the second level has the {% include i.html id="memory_card_pocket" text="Pocket Vikna card" %} for 8 emeralds. Put it in, type `a:`, then `install`. From then on Vikna opens together with the palmtop.

![Pocket Vikna](../images/pocket-vikna.png)

{% include p.html id="pocket_vikna" %} is a desktop with icons. **Click right on the display**, as with a pen, or use the arrows and <kbd>Enter</kbd>.

- The battery and the time are at the top.
- It comes with a [date book](programs/datebook.html) that reminds you, a [phone book](programs/phones.html), a notepad, a calculator and a clock.
- Programs that you install from floppies appear as icons by themselves.
- <kbd>Alt</kbd>+<kbd>X</kbd> leaves it for DOS, and `vikna` opens it again.

## Installing FreeDOS again

You deleted something important, and `C:\>` does not come any more? Or you want to begin with an empty disk? There is no floppy drive, so a {% include i.html id="memory_card_freedos" text="FreeDOS card" %} installs the system. Every programmer sells it for 5 emeralds, or craft it from an empty 512 KB card, a book and blue dye.

1. Take out the card that is in the slot, if there is one, and put this one in.
2. Restart the computer: <kbd>Ctrl</kbd>+<kbd>Alt</kbd>+<kbd>Del</kbd>.
3. Choose, then wait:
   - <kbd>Enter</kbd>: the system only, your own files stay;
   - <kbd>E</kbd> twice: **erase everything** and install the system on the empty disk;
   - <kbd>Esc</kbd>: do nothing.
4. When it says `Take out the card now`, take the card out and press a key.

After <kbd>Enter</kbd> Pocket Vikna stays on the disk, too, but does not open by itself any more: type `vikna`, or install it from its card again. After <kbd>E</kbd> the disk is that of a new computer, so install all programs again.

## Charging

You need two things from VoltCraft 0.13 or newer: the **power adapter for 12 V** with a red stripe and the **low-voltage cord**.

1. Click a 230 V socket with the adapter.
2. Click the computer with the cord, then the adapter. They may be 3 blocks apart.

![A palmtop charges from an adapter for 12 V](../images/palmtop_charging.png)

The jack is on the right, behind the COM port. While the computer is on and charges, it takes about 13 W from the adapter, and about 6 W once the battery is full. It does not charge from adapters of other voltages, and cords for 230 V do not fit. Without VoltCraft it is always charged.

## Memory cards

{% include i.html id="memory_card_512k" %} and {% include i.html id="memory_card_1mb" %} are small disks without cables. The files are on the card itself, so you can give it to somebody.

- **Into a palmtop:** click it with the card. It is drive `A:` and needs no driver.
- **Take it out:** press **Eject Card** at the right of the screen. Or point at the card that sticks out and click with an empty hand.

**To write cards on a desktop computer:**

1. Put a {% include i.html id="card_memory_reader" text="memory card reader" %} into the case. It fits an XT, a 286 and a 386.
2. Click the slot at the back of the case with the card. An empty hand takes it out, even while the computer runs.
3. Insert the {% include i.html id="floppy_360k_drives" %} and type `a:`, then `install card`. Once is enough.
4. Restart. The card is a new drive. The computer tells its letter while it starts, usually `D:`.

Now, for example, `copy c:\freedos\pbx.com d:`. Cards need no formatting.

## Portable floppy drive

{% include chain.html c="palmtop_dos|serial_cable:12|portable_floppy_drive" %}

![A palmtop with a portable floppy drive and a memory card](../images/drives.png)

The {% include i.html id="portable_floppy_drive" %} reads **3.5" floppies of 720 KB** and runs on four AA cells of VoltCraft. It needs no outlet.

**Cells:** take the drive into your hand, click in the air and put in four **of the same kind**. Zinc-carbon, alkaline and rechargeable NiCd and NiMH cells fit, and the charger of VoltCraft fills the last two. Without VoltCraft the drive just runs.

1. Click the drive with a {% include i.html id="serial_cable" text="serial cable" %}, then the palmtop.
2. Click the drive with a floppy. An empty hand takes the floppy out, <kbd>Shift</kbd> and an empty hand take the drive along.
3. On the palmtop it is drive `D:`. For example, `d:` and `install`.

It is slower than a built-in drive, and no computer can start from it. For 5.25" floppies use the drives of another computer.

## The drives of another computer

1. Connect two computers with a serial cable.
2. On the one that **lends** its drives, run `DRVLINK`. The computer does nothing else meanwhile, <kbd>Esc</kbd> stops it.
3. The palmtop gets:

| Drive | What it is |
|---|---|
| `D:` | the hard disk of the other computer |
| `E:` | its drive A: |
| `F:` | its drive B: |

`DRVLINK` is on the {% include i.html id="floppy_360k_drives" %}, and palmtops have it already. A desktop computer that wants to see the drives of another one, or a portable drive, needs `install link` once, or `install link 2` for COM2.

**Is the palmtop older than version 0.13?** Install the command `BATTERY` from the Drives floppy in a portable drive: `d:`, then `install battery`.

**A palmtop from before version 0.12?** It has no driver yet. Copy the Drives floppy to a card, insert the card and type `a:`, then `install link`.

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
