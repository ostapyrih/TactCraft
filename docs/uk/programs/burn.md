---
heading: "BURN"
description: "Записує гру на мікросхеми, скільки скажеш, і читає їх назад."
floppies: [gamedev]
run: "burn mygame 16"
with: [mcu_programmer, eprom_blank, parallel_cable]
guides: [gamedev]
programs: [asm65, try, repo]
---
| Команда | Що робить |
|---|---|
| `burn mygame` | одна мікросхема з `MYGAME.NES` |
| `burn mygame 16` | шістнадцять підряд, до 255 |
| `burn /r mygame` | читає записану мікросхему в новий файл `MYGAME.NES` |
| `burn /s` | зупиняє запис |

Поки пише, показує `Written: 3 of 16`. Будь-яка клавіша повертає в DOS, а програматор працює далі сам, навіть коли ПК вимкнено.
