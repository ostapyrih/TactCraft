---
description: "Записує твої ігри з ПК на мікросхеми, хоч шістнадцять підряд."
guides: [gamedev]
with: [eprom_blank, eprom_written, uv_eraser, parallel_cable, card_parallel]
---
{% include chain.html c="pc_case_xt|parallel_cable:8|mcu_programmer" %}

1. З'єднай його з портом LPT, а якщо стоїть VoltCraft, то й з розеткою.
2. Клацни його {% include i.html id="eprom_blank" text="чистими мікросхемами" %}, до 64.
3. На ПК: {% include p.html id="burn" %}, як-от `burn mygame 16`.
4. Готові мікросхеми забирає порожня рука.

- Одна мікросхема пишеться приблизно 4 секунди, велика гра до 13.
- Воронка подає чисті мікросхеми з будь-якого боку, крім низу, а воронка під ним забирає готові.
- `burn /r mygame` читає записану мікросхему, яка в ньому лежить, назад у файл.
- Викрутка знімає кабель. Бере 3 Вт, під час запису 9.
