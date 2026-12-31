---
heading: "BBS і VBBS"
description: "Твоя дошка оголошень: інші дзвонять модемом, лишають повідомлення й обмінюються файлами."
floppies: [bbs]
run: "bbs"
with: [phone_modem, serial_cable]
guides: [modem]
programs: [comm, xfer, pbx]
---
{% include chain.html c="pc_case_xt|serial_cable:12|phone_modem|phone_cable:64|phone_exchange" %}

1. `a:`, `install`, `c:`, а тоді `bbs`. Вона сама відповідає на дзвінки.
2. Привітання напиши у `BBS.TXT`, файли для гостей поклади в папку `FILES` поруч із програмою, наприклад `C:\FREEDOS\FILES`.
3. Дай друзям номер свого модема. Вони дзвонять через `COMM`.

| Гість натискає | Що отримує |
|---|---|
| <kbd>R</kbd>, <kbd>L</kbd>, <kbd>P</kbd> | читати, список, написати повідомлення |
| <kbd>F</kbd>, <kbd>D</kbd>, <kbd>U</kbd> | список файлів, завантажити, викласти |
| <kbd>W</kbd> | хто сюди дзвонить |
| <kbd>G</kbd> | попрощатися |

- За самим комп'ютером: <kbd>L</kbd> зайти, <kbd>K</kbd> у меню видалити повідомлення, <kbd>Esc</kbd> зупинити BBS.
- **Кілька гостей одразу:** кожному свій модем, номер і порт. `bbs 1 5 6 7` відповідає на чотирьох, до восьми ліній. Порти від COM5 дає {% include i.html id="card_multi_serial" %}.
- `VBBS` приймає одного гостя за раз.
- **`VBBS`** те саме у вікні Vikna. Користувачі, повідомлення й файли спільні.
