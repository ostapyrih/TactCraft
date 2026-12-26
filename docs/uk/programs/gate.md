---
heading: "GATE"
description: "З'єднує дві мережі через радіомодем або кабель COM."
floppies: [net]
run: "gate 1"
with: [radio_modem, serial_cable, antenna_yagi]
guides: [network, files]
programs: [net, term]
---
{% include chain.html c="pc_case_xt|serial_cable:12|radio_modem|coax_cable:32|antenna_yagi" %}

Зроби це на одному комп'ютері **кожної** мережі:

1. Під'єднай радіомодем до COM1 і в `TERM` напиши `BAUD 9600`.
2. Увімкни мережу: `net` з номером.
3. Напиши `gate 1`, де 1 це порт COM.

- Тепер це одна мережа, тож **номери не мають повторюватися**.
- Хтось поруч на тій самій частоті? Додай номер лінії, однаковий на обох кінцях: `gate 1 7`.
- Не з'єднуй ті самі дві мережі двічі.
- <kbd>Esc</kbd> зупиняє. По радіо файли йдуть довго.
