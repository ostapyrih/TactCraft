---
description: "Як писати власні програми для комп'ютерів і пристроїв TactCraft."
---
Комп'ютер у моді справжній: він виконує машинний код 8086. Тож можна писати свої програми й запускати чужі, написані для DOS на XT.

## Перша програма

Купи {% include i.html id="floppy_360k_dev" text="дискету «Програмування»" %} у програміста від Borshland, встав у A: і напиши:

```
md c:\asm
copy a:*.* c:\asm
c:
cd \asm
edit hello.asm
build hello
hello
```

На дискеті є ще гра `GUESS`, власна телефонна станція `SWITCH` і довідка `PC.TXT` з портами комп'ютера.

## Поділитися програмою

Скопіюй її на дискету, виклади в [ендер-архів](archive.html) або командою {% include p.html id="repo" %} відправ на GitHub, і її побачать усі світи.

## Керувати пристроями

Усе на COM-порті говорить звичайним текстом зі швидкістю 9600. Спершу спробуй руками з `TERM`, потім пиши програму.

| Пристрій | Приклад | Опис |
|---|---|---|
| Телефонна станція | `RING 7`, `CONNECT 3 7` | [exchange.txt](https://github.com/ostapyrih/TactCraft/blob/main/emulator/src/main/dos/exchange.txt) |
| Телефонний модем | `ATDT102`, `ATA` | [modem.txt](https://github.com/ostapyrih/TactCraft/blob/main/emulator/src/main/dos/modem.txt) |
| Радіомодем | `MYCALL`, `FREQ`, є режим KISS | `HELP` у `TERM` |
| Ретранслятор | `FREQ 438.65`, `STATUS` | `HELP` у `TERM` |
| Аналізатор спектра | `SCAN`, `PEAK` | `HELP` у `TERM` |

Початкові коди всіх наших програм відкриті: [emulator/src/main/dos](https://github.com/ostapyrih/TactCraft/tree/main/emulator/src/main/dos).
