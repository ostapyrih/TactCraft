---
description: "Екран із клавіатурою без комп'ютера всередині: друге місце за тим самим комп'ютером чи сервером."
guides: [novak, modem, connections]
with: [serial_cable, card_serial, phone_modem, server_tower]
---
{% include chain.html c="serial_terminal|serial_cable:12|server_tower" %}

1. Увімкни термінал у розетку, шнур потрібен із заземленням.
2. З'єднай {% include i.html id="serial_cable" text="кабелем COM" %} з комп'ютером, до **12 блоків**.
3. Скажи комп'ютеру, що термінал є:

| Де | Що написати |
|---|---|
| Сервер Novak | `console com1` |
| DOS | `remote com1`, програма {% include p.html id="remote" %} |

- **Без комп'ютера:** підключи термінал до {% include i.html id="phone_modem" text="модема" %} і набери `ATDT102`. Так можна читати чужу BBS.
- Лише текст: ні графіки, ні миші, ні Vikna.
- Кнопка збоку екрана міняє швидкість: 9600, 2400 або 1200. Зазвичай потрібна 9600.
