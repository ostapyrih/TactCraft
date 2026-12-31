---
heading: "TRY"
description: "Надсилає гру в картридж розробника, і вона одразу йде на телевізорі."
floppies: [gamedev]
run: "try snake"
with: [cartridge_dev, parallel_cable, console_8bit]
guides: [gamedev]
programs: [asm65, burn]
---
`TRY SNAKE` бере `SNAKE.NES`. Сам знаходить картридж на LPT1, LPT2 або LPT3.

| Що пише | Що зробити |
|---|---|
| `No developer cartridge` | встав його в приставку й під'єднай кабелем LPT |
| `The console does not understand this file` | це не гра для «Сімейка» |
| `The owner of this server has switched writing off` | запис вимкнув власник сервера |
