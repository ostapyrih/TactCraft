---
description: "Телефонна станція: з'єднує до 24 телефонів між собою. Керує нею програма на комп'ютері."
guides: [telephones, connections]
with: [serial_cable, phone_cable, floppy_360k_pbx, exchange_battery, phone_cable_multi, trunk_cable]
---
{% include chain.html c="pc_case_xt|serial_cable:12|phone_exchange|phone_cable:64|phone_rotary" %}

1. Увімкни в розетку й під'єднай кабелем COM до комп'ютера.
2. Клацни {% include i.html id="phone_cable" text="телефонним кабелем" %} телефон, потім гніздо спереду. Номер гнізда це номер лінії.
3. На комп'ютері запусти `PBX` з дискети {% include i.html id="floppy_360k_pbx" %}.

- Перша лінія має номер 101, остання 124.
- **Без запущеної програми** в слухавках тиша.
- Телефони живить сама станція. Без світла її тримає {% include i.html id="exchange_battery" %}.
- Дві станції з'єднує {% include i.html id="trunk_cable" %}, і виходить 48 ліній.
