---
heading: "MOUSE"
description: "Драйвер миші. Запусти його один раз перед Vikna, і стрілка почне рухатися."
floppies: [vikna2, vikna3]
run: "mouse"
with: [mouse_ps2, mouse_serial]
guides: [newer-computers]
programs: [vikna]
---
- Після `INSTALL` з дискети Vikna він запускається сам разом із комп'ютером.
- Знаходить мишу PS/2, а якщо її немає, то мишу на COM1 чи COM2.
- Порт миші він забирає собі: модем на той самий COM не під'єднуй.
- Щоб запускати без Vikna, допиши `mouse` у `C:\FDAUTO.BAT`.
