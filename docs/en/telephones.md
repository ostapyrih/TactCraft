---
description: "Telephone exchange, telephones, poles and numbers in TactCraft, step by step."
---
An **exchange** connects the telephones, and a **program on a computer** runs the exchange. Without it the handset is silent.

{% include chain.html c="pc_case_xt|serial_cable:12|phone_exchange|phone_cable:64|phone_rotary" %}

## Starting the exchange

1. Place a {% include i.html id="phone_exchange" %} and plug it in.
2. Put a {% include i.html id="card_serial" %} into a computer and join it to the exchange with a {% include i.html id="serial_cable" text="COM cable" %}.
3. Click a telephone with a {% include i.html id="phone_cable" text="telephone cable" %}, then a socket at the front of the exchange. The number of the socket is the number of the line.
4. Buy the {% include i.html id="floppy_360k_pbx" %} from a programmer of Dzvin Systems, boot DOS, insert the floppy and start it: `a:pbx`.

The first line has the number **101**, the second 102, and so on to 124. Telephones work as long as `PBX` runs.

{% include steps.html a="phone_com_computer|The COM cable: the socket of the card at the back of the computer;phone_com_exchange|Then the exchange;phone_cable|The telephone cable: the telephone first;phone_socket|Then a socket at the front of the exchange, here line 1" %}

![An exchange, a computer and telephones](../images/telephones.png)

## Making a call

1. Click the telephone: the handset is up and you hear the dial tone.
2. Click the holes of the dial or the buttons, for example `1`, `0`, `2`.
3. To hang up, click the telephone beside the digits, or just walk away.

{% include steps.html a="phone_dial|The handset is up, the cross-hair is on the digit 1" %}

{% include steps.html a="phone_pbx|PBX shows who calls whom" %}

| Telephone | What is special |
|---|---|
| {% include i.html id="phone_rotary" %} | has a dial |
| {% include i.html id="phone_desk" %} | has buttons |
| {% include i.html id="phone_wall" %} | hangs on a wall |
| {% include i.html id="payphone" %} | a gold nugget for 120 seconds. Lift, insert, dial. Its owner opens the box with a screwdriver |

## Setting the numbers

Type into `PBX`:

| Command | What it does |
|---|---|
| `NUM 3 200` | gives line 3 the number 200 |
| `FWD 101 102` | calls for 101 go to 102. `FWD 101 -` stops that |
| `BAR 105` | no calls from this number. `UNBAR 105` allows them |
| `LIST` | all lines |
| `SAVE` | remembers it |

The PBX floppy is protected, so `SAVE` works only after you install the program on the disk: `a:`, then `install`. To start it by itself, add `pbx` to [`FDAUTO.BAT`](dos.html#starting-something-by-itself).

## A line far away

One cable reaches 64 blocks, but they can form a chain.

{% include chain.html c="phone_exchange|phone_cable:64|phone_pole_top|phone_cable:64|phone_junction_box|phone_cable:64|phone_desk" %}

1. Stack {% include i.html id="phone_pole" text="pole sections" %} and put a {% include i.html id="phone_pole_top" text="crossarm" %} on top. It carries 24 lines.
2. Click one after the other with cables: exchange, pole, pole, telephone. Each span takes one cable.
3. The {% include i.html id="phone_junction_box" %} brings a line along a wall into a house.

{% include steps.html a="phone_pole|A cable from pole to pole;phone_boxes|On the wall: the large distribution box and the small junction box, each with a cable to a telephone" %}

![A telephone line on poles](../images/poles.png)

**Many telephones in one place:** the {% include i.html id="phone_cable_multi" %} takes 12 lines at once from the exchange to a {% include i.html id="phone_distribution_box" text="distribution box" %}. Plug the telephones into the sockets at the bottom of the box.

When a pole breaks, all lines on it are cut, and `PBX` tells you which.

## 48 lines instead of 24

1. Two serial cards in the computer, one for each exchange.
2. Join the backs of the exchanges with a {% include i.html id="trunk_cable" text="trunk cable" %}.
3. Start `pbx 12`.

The second exchange gets the numbers 201–224. Up to 8 pairs can talk within one exchange, and up to 8 between the two.

{% include steps.html a="phone_trunk|Two exchanges from behind, joined by the trunk cable" %}

## When the power fails

Click the exchange with a {% include i.html id="exchange_battery" text="48 V battery" %}, and put a {% include i.html id="ups" text="UPS" %} into the computer: without its program the exchange connects nobody.
