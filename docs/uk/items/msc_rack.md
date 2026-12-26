---
description: "Серце мобільної мережі: з'єднує дзвінки між телефонами. Потрібен один на мережу."
guides: [mobile]
with: [hlr_rack, bts_cabinet, trunk_cable, serial_cable, floppy_360k_operator, battery_cabinet]
---
{% include chain.html c="pc_case_xt|serial_cable:12|msc_rack|trunk_cable:64|bts_cabinet" %}

1. Увімкни в розетку.
2. Кабель COM до комп'ютера, порт **COM1**.
3. {% include i.html id="trunk_cable" text="Магістральним кабелем" %} з'єднай із {% include i.html id="hlr_rack" text="реєстром" %} і кожною {% include i.html id="bts_cabinet" text="шафою вишки" %}.
4. На комп'ютері запусти `MSC` з дискети {% include i.html id="floppy_360k_operator" %}.

- До **16 розмов** водночас. Мережа працює, лише поки запущено `MSC`.
- Клацни порожньою рукою: скаже, чого бракує.
- З'єднаний із {% include i.html id="phone_exchange" text="телефонною станцією" %}, дає дзвонити й на звичайні телефони.
