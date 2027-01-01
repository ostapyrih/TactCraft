---
heading: "Phone book"
description: "Імена й номери. Шле й читає SMS і дзвонить на комп'ютери через телефон у підставці."
floppies: [pocket]
run: "phones"
with: [palmtop_dos, phone_data_cable, phone_charger, phone_gsm_candybar]
guides: [palmtop, mobile]
programs: [pocket_vikna, comm, datebook]
---
![Phone book](../../images/phones.png)

{% include chain.html c="palmtop_dos|phone_data_cable:12|phone_charger" %}

Постав увімкнений GSM-телефон у підставку, вибери людину й натисни потрібну клавішу.

| Клавіша | Що робить |
|---|---|
| <kbd>N</kbd>, <kbd>E</kbd>, <kbd>D</kbd> | додати, змінити, видалити |
| <kbd>M</kbd> | написати SMS. Порожній рядок закінчує текст |
| <kbd>R</kbd> | прочитати повідомлення з телефону |
| <kbd>C</kbd> | подзвонити на інший **комп'ютер** із модемом |

- Говорити голосом через комп'ютер не можна, для цього візьми сам телефон.
- Телефони 1G повідомлень не мають.
- Номери спільні з [COMM](comm.html), це файл `HAYCOMM.DIR`.
