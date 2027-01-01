---
description: "Joins computers by radio: messages and files over a distance, without a cable."
guides: [files, connections, network]
with: [serial_cable, coax_cable, antenna_whip, antenna_yagi, card_serial]
---
{% include chain.html c="pc_case_xt|serial_cable:12|radio_modem|coax_cable:32|antenna_yagi" %}

1. With VoltCraft, plug it in through an [adapter for 12 V](../power.html#small-devices-and-adapters).
2. A COM cable to the computer, an {% include i.html id="coax_cable" text="antenna cable" %} to the antenna.
3. Do the same at the other end.
4. In `TERM` give them different call signs and the same frequency: `MYCALL BASE`, `FREQ 144.8`.

- Works at **144–146 MHz**. Radios on that frequency hear it squeal.
- It carries no voice, there are [radios](../walkies.html) for that.
- The button at the front switches it off and on.
- Click it anywhere else with an empty hand: it shows frequency, speed and whether it has an antenna.
