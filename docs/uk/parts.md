---
description: "Деталі комп'ютера XT у TactCraft: що обов'язкове, що куди ставити й скільки споживає."
---
Тут про комп'ютери покоління **XT**. Кожна деталь має свій роз'єм, тож поставити її не туди не вийде. Для **286 і 386** є [окрема сторінка](newer-computers.html).

## Без чого не запуститься

{% include i.html id="motherboard_xt" %}, {% include i.html id="cpu_8086" %}, {% include i.html id="bios_chip" %}, пам'ять, одна відеокарта та блок живлення.

## Усі деталі

| Деталь | Місць | Споживає, Вт | Навіщо |
|---|---|---|---|
| {% include i.html id="motherboard_xt" %} | 1 | 15 | основа, став першою |
| {% include i.html id="cpu_8086" %} | 1 | 1,5–2 | |
| {% include i.html id="bios_chip" %} | 1 | 1 | |
| {% include i.html id="ram_64k" %} | 4 разом | 1,5–2 | |
| {% include i.html id="ram_256k" %} | 4 разом | 2–3 | |
| {% include i.html id="card_mda" %} | слот ISA | 6 | чіткий зелений текст |
| {% include i.html id="card_cga" %} | слот ISA | 6 | колір і графіка |
| {% include i.html id="card_floppy_xt" %} | слот ISA | 5 | потрібен дисководам |
| {% include i.html id="card_mfm_xt" %} | слот ISA | 9 | потрібен жорсткому диску |
| {% include i.html id="card_serial" %} | слот ISA | 4 | один порт COM |
| {% include i.html id="card_parallel" %} | слот ISA | 3 | один порт LPT для принтера |
| {% include i.html id="card_sound" %} | слот ISA | 6 | [музика й звук](sound.html) |
| {% include i.html id="card_ne1000" %} | слот ISA | 5 | [мережа](network.html) |
| {% include i.html id="floppy_drive_360k" %} | 2 | 3–12 | A: і B: |
| {% include i.html id="hard_drive_mfm_20mb" %} | 1 | 12–15, на старті 30 | диск C: |
| {% include i.html id="case_fan" %} | 1 | 2 | майже вдвічі менше нагріву |
| {% include i.html id="ups" %} | 1 | | близько 13 хвилин без струму |
| {% include i.html id="psu_xt_63w" %} | 1 | дає 63 | вистачить на два дисководи |
| {% include i.html id="psu_xt_130w" %} | 1 | дає 130 | потрібен для жорсткого диска |

Слотів ISA всього **вісім**, карти можна ставити в будь-який.

## Скільки пам'яті

Максимум **640 КБ**: дві мікросхеми по 256 КБ і дві по 64 КБ. Для всіх наших програм вистачить 512 КБ.

## Міняти деталі

Вимкни комп'ютер, відкрий корпус викруткою й переклади деталі. Якщо вийняти карту, її кабель від'єднається. Файли на диску лишаються на диску, навіть якщо переставити його в інший комп'ютер.
