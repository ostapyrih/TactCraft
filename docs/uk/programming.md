---
description: "Як писати власні програми для комп'ютерів і пристроїв TactCraft."
---
Комп'ютер у моді справжній: він виконує машинний код 8086. Тож можна писати свої програми й запускати чужі, написані для DOS на XT.

## Встановити

Купи {% include i.html id="floppy_360k_dev" text="дискету «Програмування»" %} у програміста від Borshland, встав у A: і напиши:

```
a:
install
c:
```

На ній дві мови:

| | {% include p.html id="basic" %} | Асемблер, {% include p.html id="build" %} |
|---|---|---|
| **Кому** | якщо ще не програмував | якщо треба найшвидше й найменше |
| **Спробувати** | `cd \basic`, `basic snake` | `cd \asm`, `build hello`, `hello` |
| **Подивитися, як зроблено** | `edit snake.bas` | `edit hello.asm` |
| **Готова програма** | `basic /c snake` робить `SNAKE.COM` | одразу `.COM` |

Довідка лежить поруч: `BASIC.TXT` про мову, `PC.TXT` про порти комп'ютера. Для вікон Vikna поки лише асемблер, приклад `WINDOW`.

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
