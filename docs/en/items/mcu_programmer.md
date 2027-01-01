---
description: "Writes your games from a PC on chips, sixteen in a row if you like."
guides: [gamedev]
with: [eprom_blank, eprom_written, uv_eraser, parallel_cable, card_parallel]
---
{% include chain.html c="pc_case_xt|parallel_cable:8|mcu_programmer" %}

1. Connect it to an LPT port, and to an [adapter for 12 V](../power.html#small-devices-and-adapters) if VoltCraft is installed.
2. Click it with {% include i.html id="eprom_blank" text="blank chips" %}, up to 64.
3. On the PC: {% include p.html id="burn" %}, for example `burn mygame 16`.
4. An empty hand takes the finished chips.

- A chip takes about 4 seconds, a large game up to 13.
- A hopper brings blank chips, and a hopper below takes the finished ones away.
- `burn /r mygame` reads the written chip in it back into a file.
- The screwdriver removes the cable. It takes 3 W, and 9 while writing.
