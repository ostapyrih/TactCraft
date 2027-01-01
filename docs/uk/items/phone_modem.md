---
description: "Комп'ютер дзвонить іншому комп'ютеру телефонною лінією."
guides: [modem, connections, network]
with: [serial_cable, phone_cable, phone_exchange, floppy_360k_comm, floppy_360k_bbs]
---
{% include chain.html c="pc_case_xt|serial_cable:12|phone_modem|phone_cable:64|phone_exchange" %}

1. Якщо стоїть VoltCraft, увімкни його через [блочок на 12 В](../power.html#дрібні-пристрої-й-блочки).
2. Кабель COM до комп'ютера, телефонний кабель до {% include i.html id="phone_exchange" text="станції" %}.
3. Запусти `COMM`, натисни <kbd>Alt</kbd> + <kbd>D</kbd> і набери номер.

- На другому кінці теж потрібні модем і комп'ютер.
- З програмою `BBS` комп'ютер сам відповідає на дзвінки.
- Кнопка спереду вимикає його й вмикає. Вимкнений кладе слухавку.
- Клацни порожньою рукою повз кнопку: скаже, чого бракує.
