---
heading: "TERM"
description: "Розмова з будь-чим на порту COM: надрукував команду, побачив відповідь."
floppies: [freedos, operator]
run: "term"
with: [serial_cable, radio_modem, phone_modem, repeater, bts_cabinet]
guides: [files, programming]
programs: [comm, xfer, hlr]
---
Так налаштовують радіомодем, ретранслятор, вишку й аналізатор. А два комп'ютери з кабелем можуть просто листуватися.

| Команда | Що робить |
|---|---|
| `term` | відкриває COM1 |
| `term 2` | відкриває COM2, буває до 4 |
| <kbd>Esc</kbd> | вихід |

- Радіомодем відповідає `cmd:`, телефонний на `AT` каже `OK`. Більшість пристроїв розуміють `HELP`.
- Мовчить? Перевір, чи пристрій увімкнений і чи той порт.
- Є й на кишеньковому.
