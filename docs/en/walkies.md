---
description: "CB, VHF and UHF walkie-talkies, base station, repeater and antennas in TactCraft."
---
> Voices need the mod [Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat) on the server and for each player.

## Start talking

1. Take the radio and press <kbd>Shift</kbd> + use: its panel opens.
2. Switch it on with the **green lamp** at the lower left.
3. Choose a channel with the wheel; with <kbd>Shift</kbd> ten at once. **Everybody needs the same kind of radio and the same channel.**
4. **Hold use** to talk and let go to listen. If your voice chat is set to push to talk, hold its key too.

{% include steps.html a="radio_panel|The panel. The green lamp at the lower left is the power;radio_talk|Talking: the frequency and a red TX in the corner" %}

| Radio | Channels | Flat land, blocks | Hills, blocks |
|---|---|---|---|
| {% include i.html id="walkie_cb" %} | 40 | about 1000 | about 370 |
| {% include i.html id="walkie_vhf" %} | 81 | about 1900 | about 320 |
| {% include i.html id="walkie_uhf" %} | 401 | about 2400 | about 190 |

A model gave these ranges. Your world will differ.

- **Squelch** hides the noise. At 0 you hear everything, even a very weak signal.
- **Two on one channel** at once disturb each other. Take turns.
- **The battery** fills up in a {% include i.html id="phone_charger" %} in about 15 minutes. Click it with the radio.
- A radio that is switched on is heard even from your inventory.

{% include steps.html a="radio_charger|A radio in its charger" %}

## Base station

{% include chain.html c="radio_base_station|coax_cable:32|antenna_whip" %}

25 W on VHF and UHF, 4 W on CB. **Everybody within 16 blocks** hears it.

1. Plug it in and connect an antenna: whip or beam for VHF and UHF, {% include i.html id="antenna_wire" text="wire" %} for CB.
2. **Click its display or knob** and the panel opens: the green lamp is the power, the red one changes the band.
3. Hold use on **any other part** of it to talk.

{% include steps.html a="radio_coax_station|The antenna cable: the socket at the back of the radio first;radio_coax_antenna|Then the antenna;radio_display|The display opens the panel;radio_station_talk|Anywhere else: hold and talk" %}

![Radio devices](../images/stations.png)

## Repeater

It hears a weak radio and sends it on with 25 W. Put it on a hill, and two people on opposite sides hear each other. It works even when nobody is near.

{% include chain.html c="antenna_whip|coax_cable:32|repeater|coax_cable:32|antenna_whip" %}

1. Plug it in.
2. Connect **two antennas**. The first receives, the second sends.
3. Click it with an empty hand and it tells you its frequencies. **The top lamp** at the front is its switch. At first it sends on **145.600** and listens on **145.000**.

{% include steps.html a="radio_repeater_back|Two cables at the back, one to each antenna;radio_repeater_lamp|The top lamp is the switch" %}

{% include steps.html a="radio_repeater_tells|Click it with an empty hand and it tells you its frequencies" %}

**On a VHF radio:** choose 145.600 and press the **middle lamp** of the panel. The frequency shows `R`, and the radio talks on 145.000 by itself. Those who only listen do not need the lamp.

{% include steps.html a="radio_shift|The middle lamp is on, and the frequency shows R" %}

**To change the frequency,** connect a computer with a COM cable and start `TERM`.

| Command | What it does |
|---|---|
| `STATUS` | how it is set and what it hears |
| `FREQ 438.65` | another frequency for sending, UHF too |
| `SQL 3` | how strong a signal has to be, 1–9 |
| `TOT 60` | longest transmission in seconds |
| `OFF`, `ON` | switches it |
