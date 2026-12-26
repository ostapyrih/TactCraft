---
heading: "XFER"
description: "Передає файл на інший комп'ютер кабелем, радіомодемом або телефоном."
floppies: [freedos, comm, bbs]
run: "xfer get"
with: [serial_cable, radio_modem, phone_modem]
guides: [files, modem]
programs: [comm, bbs, ftp, drvlink]
---
Спершу запусти там, де **приймають**, потім там, де **надсилають**:

| Хто | Команда |
|---|---|
| приймає | `xfer get` |
| надсилає | `xfer send letter.txt` |

| Куди покласти | Команда |
|---|---|
| у папку | `xfer get c:\games` |
| на дискету B: | `xfer get b:` |
| під іншою назвою | `xfer get c:\new.txt` |
| через COM2 | `xfer get c:\games 2` |

- Пошкоджені шматки він надсилає ще раз сам.
- Під час дзвінка запускай його з `COMM`: <kbd>Alt</kbd>+<kbd>S</kbd> надіслати, <kbd>Alt</kbd>+<kbd>R</kbd> прийняти.
- <kbd>Esc</kbd> зупиняє.
