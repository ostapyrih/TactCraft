---
description: "Shows the whole air on a screen: who sends, on which frequency and how strongly."
guides: [spectrum]
with: [coax_cable, antenna_yagi, antenna_whip, serial_cable]
---
{% include chain.html c="spectrum_analyzer|coax_cable:32|antenna_yagi" %}

1. Plug it in. It hears farther with an antenna, but works without one.
2. The button at the front switches it on, a click on the device opens the screen.
3. Right-click a signal on the screen to **listen** to it, or type its frequency below.

- Finds a free frequency, a jammer or the reason why nothing gets through.
- With a {% include i.html id="antenna_yagi" text="beam antenna" %} it shows where a signal comes from.
- It sends nothing itself. It can report to a computer over COM.
