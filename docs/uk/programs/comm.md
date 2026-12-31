---
heading: "COMM і VCOMM"
description: "Дзвонить модемом на інший комп'ютер або BBS. Має телефонну книгу й передає файли."
floppies: [comm]
run: "comm"
with: [phone_modem, phone_charger, phone_data_cable, serial_cable]
guides: [modem, palmtop]
programs: [bbs, xfer, term]
---
{% include chain.html c="pc_case_xt|serial_cable:12|phone_modem|phone_cable:64|phone_exchange" %}

| Клавіші | Що роблять |
|---|---|
| <kbd>Alt</kbd>+<kbd>D</kbd> | набрати номер або ім'я з книги |
| <kbd>Alt</kbd>+<kbd>A</kbd> | додати в книгу |
| <kbd>Alt</kbd>+<kbd>S</kbd>, <kbd>Alt</kbd>+<kbd>R</kbd> | надіслати файл, прийняти файл |
| <kbd>Alt</kbd>+<kbd>H</kbd> | покласти трубку |
| <kbd>F1</kbd>, <kbd>Alt</kbd>+<kbd>X</kbd> | підказка, вихід |

- **Відповісти на дзвінок:** коли бачиш `RING`, напиши `ATA`.
- **Модем на COM2:** `comm 2`.
- **`VCOMM`** те саме у вікні Vikna, з тією самою книгою.
- На тій самій дискеті {% include p.html id="remote" %} для {% include i.html id="serial_terminal" text="термінала" %}.
- Працює і з мобільним телефоном у зарядній підставці.
