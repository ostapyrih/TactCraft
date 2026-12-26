---
heading: "DRVLINK"
description: "Диски іншого комп'ютера або портативний дисковод через кабель COM, як звичайні літери дисків."
floppies: [drives]
run: "drvlink"
with: [serial_cable, portable_floppy_drive, palmtop_dos]
guides: [palmtop]
programs: [carddrv, xfer]
---
{% include chain.html c="palmtop_dos|serial_cable:12|pc_case_xt" %}

| Комп'ютер | Що зробити |
|---|---|
| **позичає** свої диски | `drvlink`, на COM2 `drvlink 2`. <kbd>Esc</kbd> зупиняє |
| **користується** ними | один раз `install link` з дискети й перезапуск |

| Диск | Що це |
|---|---|
| `D:` | жорсткий диск іншого комп'ютера або портативний дисковод |
| `E:`, `F:` | його дисководи A: і B: |

- Кишеньковий уже має драйвер, для нього `install link` не потрібен.
- Поки комп'ютер позичає диски, більше він нічого не робить.
- Близько 8 КБ за секунду. Літери можуть бути іншими, якщо в тебе більше дисків.
