---
heading: "TALK"
description: "Чат для всіх, хто ввійшов на сервер Novak."
floppies: [novakdos]
run: "talk"
guides: [novak]
programs: [novak, login, mail]
---
Спершу {% include p.html id="novak" %} і вхід під своїм ім'ям. Друкуй і натискай <kbd>Enter</kbd>, <kbd>Esc</kbd> закінчує.

| Команда | Що робить |
|---|---|
| `TALK` | спільна кімната `LOBBY` |
| `TALK GAMES` | кімната `GAMES`. Її чують лише ті, хто в ній |
| `/ROOM GAMES` | перейти туди під час розмови |
| `/WHO` | хто ввійшов на сервер |

- Хто зайшов пізніше, бачить останнє сказане в кімнаті. Після перезапуску сервера воно зникає.
- Замка на кімнатах немає: знаєш назву, то ввійдеш. Для особистого є {% include p.html id="mail" %}.
- У Vikna є іконка «Talk».
