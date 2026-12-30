---
heading: "NOVAK"
description: "Вмикає мережу, додає диск F: із сервера й питає, хто ти."
floppies: [novakdos]
run: "novak ivan"
with: [card_ne1000, card_ne2000]
guides: [novak]
programs: [login, novakserver, net]
---
1. Встанови дискету: `a:`, `install`. Перезавантаж комп'ютер.
2. Напиши `novak` або одразу з ім'ям: `novak ivan`.
3. Введи пароль. Тепер `f:` це сервер.

- Без жорсткого диска запускай прямо з дискети: `a:`, `novak`.
- Працює поруч із {% include p.html id="net" %}: можна мати і `F:`, і чат з FTP.
- Драйвер `NVX` лишається в пам'яті, доки не вимкнеш комп'ютер. Інша літера диска: `NVX G`.
