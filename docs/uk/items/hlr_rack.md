---
description: "Реєстр абонентів: видає номери мобільним телефонам і пам'ятає, хто є в мережі."
guides: [mobile]
with: [msc_rack, sim_card, trunk_cable, serial_cable, floppy_360k_operator]
---
{% include chain.html c="msc_rack|trunk_cable:64|hlr_rack" %}

1. Увімкни в розетку й з'єднай із {% include i.html id="msc_rack" text="комутатором" %} магістральним кабелем.
2. Клацни його {% include i.html id="sim_card" text="SIM-карткою" %}, телефоном 1G або пейджером: вони отримають номер.

- Зберігає SMS для тих, хто поза мережею.
- Програма `HLR` на комп'ютері змінює номери, блокує абонентів і дає мережі назву.
