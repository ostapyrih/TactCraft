---
heading: "Phone book"
description: "Names and numbers. Sends and reads text messages and calls computers with a telephone in its cradle."
floppies: [pocket]
run: "phones"
with: [palmtop_dos, phone_data_cable, phone_charger, phone_gsm_candybar]
guides: [palmtop, mobile]
programs: [pocket_vikna, comm, datebook]
---
![Phone book](../../images/phones.png)

{% include chain.html c="palmtop_dos|phone_data_cable:12|phone_charger" %}

Put a GSM telephone that is on into the cradle, choose somebody and press a key.

| Key | What it does |
|---|---|
| <kbd>N</kbd>, <kbd>E</kbd>, <kbd>D</kbd> | new, edit, delete |
| <kbd>M</kbd> | write a message. An empty line ends it |
| <kbd>R</kbd> | read the messages in the telephone |
| <kbd>C</kbd> | call another **computer** with a modem |

- It is not for talking: take the telephone itself for that.
- Telephones of the first generation have no messages.
- The numbers are the same as in [COMM](comm.html), in the file `HAYCOMM.DIR`.
