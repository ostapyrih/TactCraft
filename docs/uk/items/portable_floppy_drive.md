---
description: "Дисковод на батарейках для порту COM: дискети для кишенькового комп'ютера."
guides: [palmtop]
with: [palmtop_dos, serial_cable, floppy_720k_blank, floppy_360k_drives]
---
{% include chain.html c="palmtop_dos|serial_cable:12|portable_floppy_drive" %}

1. З VoltCraft поклади в нього чотири однакові батарейки AA: візьми дисковод у руку й клацни в повітрі.
2. З'єднай {% include i.html id="serial_cable" text="кабелем COM" %} із комп'ютером.
3. Клацни його дискетою. На кишеньковому це диск `D:`.

- Читає лише дискети **3,5" на 720 КБ**.
- <kbd>Shift</kbd> + порожня рука забирає його із собою.
- Звичайному комп'ютеру потрібен драйвер із дискети {% include i.html id="floppy_360k_drives" %}: `install link`.
