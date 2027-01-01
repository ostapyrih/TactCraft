---
description: "Spectrum analyser and jammer in TactCraft: see who is on the air and find a transmitter."
---
## Spectrum analyser

It shows who is on the air now and how strong. The levels now are at the top, what was before is below.

{% include chain.html c="spectrum_analyzer|coax_cable:32|antenna_yagi" %}

1. Plug it in. It hears farther with an antenna, but works without one.
2. Its power button is green when it is on and red when it is off.
3. Click it to open its screen.

| Do this | What it does |
|---|---|
| mouse wheel | wider or narrower |
| drag, or the arrows <kbd>←</kbd> <kbd>→</kbd> | move |
| point | frequency and level there |
| click | **listen** to exactly this frequency; click again for silence |
| right click | listen to the strongest signal nearby |
| <kbd>↑</kbd> <kbd>↓</kbd> | the next channel up or down |
| **Frequency** field | type it, such as `145.5`, and press <kbd>Enter</kbd> |
| **Silence** | stop listening |
| buttons below | jump to CB, VHF, UHF, 900 MHz |

![The screen of the analyser](../images/analyzer.png)

### Finding a transmitter

1. Connect a {% include i.html id="antenna_yagi" text="beam antenna" %}.
2. Place it facing one way, then another, and remember where the level is highest. The source is there.
3. Repeat it from another place. The transmitter is where the two directions cross.

### Listening in

Right-click the signal of a radio or of a **1G** telephone: 1G is not encrypted, so everybody near the analyser hears the call. On the frequency of the telephone you hear the one who speaks into it, 45 MHz higher both. **GSM** is encrypted and gives only noise. Voices need Simple Voice Chat.

A radio modem at 1200 bit/s squeals and rattles, at 9600 it sounds like noise. A walkie-talkie plays the same: if it squeals, there is a modem on the channel and not a person.

### From a computer

A COM cable and `TERM`: `FREQ 145`, `SPAN 2`, `SCAN`, `PEAK`, `LISTEN 895.4`, `LISTEN OFF`. `HELP` shows the rest.

## Jammer

{% include chain.html c="jammer|coax_cable:32|antenna_whip" %}

- **The power button** at the front switches it on and off.
- **A click anywhere else** opens its panel: channel, band, power up to 20 W.
- **One channel** gets all the power. **1 MHz** covers many channels, each of them less.

It disturbs your own radios and radio modems too. And the analyser shows it, so you can be found.
