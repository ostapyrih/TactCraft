---
description: "Картридж із грою гравця або з файлом власника сервера."
guides: [gamedev, console]
with: [console_8bit, eprom_written, cartridge_blank]
---
## Гра гравця

Склади {% include i.html id="eprom_written" text="мікросхему з грою" %} і {% include i.html id="cartridge_blank" text="порожній картридж" %} на верстаку. Назву міняє ковадло. Покладеш картридж на верстак сам, отримаєш мікросхему й порожній картридж назад.

## Файл власника сервера

Зробити його може лише власник сервера:

1. У налаштуваннях сервера для мода став `cartridgeFiles = true`.
2. Поклади файл `.nes` у папку `config/tactcraft/cartridges`.
3. Введи `/tactcraft cartridge назва.nes`.

- За права відповідає власник. Файл отримує кожен гравець, який бачить гру.
- Підтримуються мікросхеми NROM, MMC1, UxROM, CNROM, MMC3 та AxROM. Якщо у файлі інша, приставка про це скаже.
