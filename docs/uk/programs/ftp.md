---
heading: "FTP"
description: "Бере файли з іншого комп'ютера в мережі й кладе туди свої."
floppies: [net]
run: "ftp 192.168.1.5"
guides: [network]
programs: [share, net, xfer]
---
На тому комп'ютері має працювати `SHARE`. Користувач `guest`, пароль `guest`.

| Команда | Що робить |
|---|---|
| `DIR`, `CD` | файли, інша папка |
| `GET letter.txt` | забрати файл |
| `PUT letter.txt` | покласти свій |
| `QUIT` | вихід |

Якщо обидва комп'ютери з Vikna, зручніше Workgroups.
