---
description: "Your own mobile network in TactCraft: towers, switching centre, numbers, SIM cards, calls and SMS."
---
A mobile telephone works near a **tower**, and a **computer with the program `MSC`** runs the network. One network can serve a whole server.

{% include chain.html c="pc_case_xt|serial_cable:12|msc_rack|trunk_cable:64|bts_cabinet|coax_cable:32|cell_antenna_omni" %}

![A tower, the switching centre and telephones](../images/towers.png)

## What you need

| Device | What for |
|---|---|
| {% include i.html id="msc_rack" %} | connects calls, up to 16 at once |
| {% include i.html id="hlr_rack" %} | gives out numbers, knows the subscribers, keeps SMS for those out of reach |
| {% include i.html id="bts_cabinet" %} | the cabinet at the tower. It needs a **three-phase** socket of VoltCraft |
| {% include i.html id="bts_carrier_module" %} | at least one in the cabinet: 7 conversations with the first, 8 more with each other one, up to 5 |
| {% include i.html id="cell_antenna_omni" %} or {% include i.html id="cell_antenna_sector" %} | the first one covers all around, the second reaches farther in one direction. Up to three on a cabinet |
| {% include i.html id="mast_section" %} | the higher the antenna, the farther it reaches. {% include i.html id="mast_light" %} is only for looks |
| a computer with two {% include i.html id="card_serial" text="COM cards" %} | for the programs `MSC` and `HLR` |

## Start the network

1. Place the centre, the register and the cabinet and plug them in.
2. Connect the centre to the register with a {% include i.html id="trunk_cable" text="trunk cable" %}, then the centre to the cabinet.
3. Connect the cabinet to an antenna on a mast with a {% include i.html id="coax_cable" text="coaxial cable" %}. Click the cabinet with a carrier module.
4. Connect **COM1** to the centre and **COM2** to the register with {% include i.html id="serial_cable" text="COM cables" %}.
5. Buy the {% include i.html id="floppy_360k_operator" text="Operator floppy" %} from a programmer of Sota Telecom and install it: `a:`, then `install`.
6. Type `msc`. **The network works only while `MSC` is running.**

Click the cabinet with an empty hand: it says what is missing. A green lamp means that all is well.

![The cables at the back](../images/mobile_back.png)

## Get a number

**GSM:** click the register with a {% include i.html id="sim_card" text="SIM card" %} and it gets a number; the first one is 5001. Take the card into the left hand, the telephone into the right one and press **Shift + right click**. The card comes out the same way.

**1G and pagers:** click the register with the telephone itself.

Then open the telephone with a right click and switch it on with the green button.

## Telephones

| Telephone | Network | Power | What is special |
|---|---|---|---|
| {% include i.html id="phone_bag" %} | 1G | 6 W | the best reception, a large battery |
| {% include i.html id="phone_brick" %} | 1G | 1 W | |
| {% include i.html id="phone_compact" %} | 1G | 1 W | |
| {% include i.html id="phone_flip" %} | 1G | 0.6 W | the weakest |
| {% include i.html id="phone_gsm_candybar" %} | GSM | 2 W | SMS, small |
| {% include i.html id="phone_gsm_brick" %} | GSM | 5 W | SMS, reaches farther |
| {% include i.html id="pager" %} | both | only receives | shows who called, and SMS |

A tower serves **either** GSM **or** 1G. The {% include i.html id="phone_charger" %} charges them all. The batteries are nickel-cadmium, as they were then. With VoltCraft a new telephone comes only a third full, and its battery wears with time.

## Call and write

![A message on the screen of a telephone](../images/mobile.png)

- **To call,** dial and press the green button. The keyboard works, too: digits, <kbd>Enter</kbd>, <kbd>Backspace</kbd>.
- **To answer,** open the telephone and press the green button. The red one hangs up.
- **Menu:** the green button without a number. It has names, messages and the power switch.
- **SMS** wait until the telephone is on. They have room for 160 Latin or 70 other characters.
- The telephone has to be **on and in your inventory**. During a call you may close the window and walk: towers hand the call over to each other.

Voices need the mod Simple Voice Chat.

## Far away

With an omnidirectional antenna and 20 W a tower reaches about **2700 to 4400 blocks** on a plain and **200 to 500** in mountains. There the height matters: a mast of 30 blocks reaches almost twice as far as one of 12.

Each trunk cable spans up to 64 blocks; go on over [poles](telephones.html). Over mountains, {% include i.html id="microwave_dish" text="dishes" %} are better:

{% include chain.html c="msc_rack|trunk_cable:64|microwave_dish|screwdriver|microwave_dish|trunk_cable:64|bts_cabinet" %}

1. Place two dishes **facing each other** with nothing in between.
2. Click one with the screwdriver, then the other.
3. Click with an empty hand: it shows the reserve of the signal, which has to be above zero.

## Several towers

Neighbouring towers need **different carriers**, or they disturb each other. Connect a computer to the COM port of the cabinet and type in `TERM`:

| Command | What it does |
|---|---|
| `CHAN 12` | the first carrier, 1 to 124. Each further module takes the next but one |
| `MODE 1G` | for 1G telephones. `MODE GSM` goes back |
| `POWER 20` | power, 1 to 40 W |
| `ON`, `OFF`, `STATUS` | switch it, show its state |

## Commands of the operator

In `MSC`:

| Command | What it does |
|---|---|
| `LIST` | who talks now |
| `STATUS` | what is connected to the centre |
| `FIND 5001` | whether a subscriber can be reached |
| `FWD 5001 5002` | calls to 5001 go to 5002. `FWD 5001 -` stops it |
| `SAVE` | remembers it |

Numbers are the business of `HLR`, which opens the register at COM2:

| Command | What it does |
|---|---|
| `LIST` | all subscribers |
| `NUM 5001 5777` | changes a number; it has 4 digits |
| `BAR 5001`, `UNBAR 5001` | locks out or lets in again |
| `DEL 5001` | forgets a subscriber; the card is dead then |
| `NAME SOTA` | the name that telephones show |

DOS runs one program at a time, so the network stands still while you use `HLR`. A second computer for the register helps.

## Calls to ordinary telephones

Connect the [telephone exchange](telephones.html) to the centre with a trunk cable. The computer of the exchange has to run the **new** `PBX` 1.2. From a mobile dial the number of the line, such as `101`, and from an ordinary telephone the mobile number, such as `5001`.

## Two networks: roaming

To let the subscribers of two operators use each other's towers:

1. Join the **switching centres** with a trunk cable or dishes.
2. Type `ROAM NORD ON` in the `HLR` of the first network, where `NORD` is the name of the second. Allow the first one in the second in the same way. Both have to agree.
3. The numbers must differ: `FIRST 6001` tells a new register where to begin.

A guest sees an `R` after the name of the network. At home a telephone returns to its own network by itself. `ROAM NORD OFF` ends it.

## When the power fails

Put a {% include i.html id="battery_cabinet" %} **right beside** the cabinet of a tower, the centre, the register, a dish, a repeater or a telephone exchange and click it with batteries, {% include i.html id="exchange_battery" %}, up to four. Its neighbour charges it while there is power. A dish runs on an adapter and charges it slowly, a battery takes most of a day.

Batteries of VoltCraft work, too, with **48 V** DC: plus to the terminal at the back, minus to the one on top.

## Telephone and computer

A telephone in its charger can be a modem and send messages from your programs, see [Palmtop](palmtop.html).

## No signal?

| Text | What to do |
|---|---|
| No network | the tower is far, off, or in another `MODE` |
| Not registered | click the register with the SIM card or the telephone |
| Wrong number | `MSC` is not running, or there is no such number |
| Network busy | put another module into the cabinet |
| Not reachable | the other one is off or without coverage |
| Signal lost | a weak signal, interference or a jammer. Look with the [analyser](spectrum.html) at 890 to 960 MHz |
