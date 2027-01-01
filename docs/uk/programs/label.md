---
heading: "LABEL"
description: "Друкує картинку на наліпках для картриджів."
floppies: [gamedev]
run: "label game.bmp 16"
with: [printer_dot_matrix, label_blank, printer_ribbon_color]
guides: [printer, gamedev]
programs: [paint, game, burn]
---
| Команда | Що робить |
|---|---|
| `label game.bmp` | одна наліпка |
| `label game.bmp 16` | шістнадцять підряд, найбільше 99 |
| `label game.bmp 16 "Moia hra"` | ще й назва на кожній |
| `label game.bmp /b` | лише чорним, для звичайної стрічки |

Картинку `.BMP` малюєш у [PAINT](paint.html). Білі краї `LABEL` обрізає сам і стискає малюнок до 32 × 32 точок, тому малюй велико й просто.
