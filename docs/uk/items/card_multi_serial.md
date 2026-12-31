---
description: "Чотири порти COM на одній карті: кілька модемів для BBS або термінали."
guides: [modem, connections]
with: [serial_rj45_cable, serial_cable, phone_modem, serial_terminal]
---
{% include chain.html c="pc_case_xt|serial_cable:12|phone_modem|phone_cable:64|phone_exchange" %}

1. Встав карту у вільний слот, підходить будь-який комп'ютер від XT.
2. На кожне гніздо RJ-45 постав {% include i.html id="serial_rj45_cable" text="перехідник" %}: клацни ним карту ззаду.
3. Далі звичайний {% include i.html id="serial_cable" text="кабель COM" %} до модема чи термінала.

- Перша карта дає **COM5–COM8**, друга **COM9–COM12**.
- DOS і BIOS цих портів не знають, їх розуміє {% include p.html id="bbs" %}: `bbs 5 6 7 8` відповідає на чотири дзвінки одразу.
- `COMM`, `XFER` і `REMOTE` працюють лише з COM1–COM4.
