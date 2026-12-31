---
heading: "SERVER"
description: "Серверна система Novak NetWork 3.11: тримає спільні файли для інших комп'ютерів."
floppies: [novak]
run: "server"
with: [server_tower, card_ne2000, ups]
guides: [novak]
programs: [novak, login]
---
Лише для 386, від 2 МБ пам'яті. Запускається з DOS і займає комп'ютер повністю.

| Команда | Що робить |
|---|---|
| `USER ADD`, `DELETE`, `PASSWORD`, `LIST` | користувачі |
| `GRANT R`, `RW` або `NONE` | права на папку: `GRANT RW IVAN VOL1:GAMES` |
| `RIGHTS` | кому що дозволено |
| `CONNECTIONS` | хто увійшов. `CONNECTIONS CLEAR 2` від'єднає другого |
| `QUEUE` | принтер і черга друку. `QUEUE DELETE 3` скасує роботу 3 |
| `LOAD MONITOR` | навантаження, пам'ять, мережа |
| `LOAD TCPIP ADDR=192.168.1.10` | адреса сервера в мережі, відповідає на `PING` |
| `LOAD HTTPD` | показує [сайт](../sites.html) з `SYS:WEB` |
| `LOAD DNS` | імена замість номерів. `HOST ADD SHOP 5`, `HOST DELETE SHOP`, `HOST` |
| `LOAD DHCP FROM=100 TO=199` | роздає адреси тим, хто пише `NET AUTO`. `LEASES` показує кому |
| `MIRROR START` | другий диск стає [дзеркалом](../novak.html#дзеркало-щоб-нічого-не-зникло) першого. `MIRROR` каже, як справи, `MIRROR STOP` вимикає |
| `BACKUP SYS`, `RESTORE SYS`, `TAPE` | [копія на касеті](../novak.html#копія-на-касеті) |
| `CONSOLE COM1` | консоль ще й на терміналі, `CONSOLE OFF` вимикає |
| `STARTUP` | що виконується при запуску. `STARTUP ADD LOAD HTTPD`, `STARTUP DELETE 4` |
| `VOLUMES`, `MEMORY`, `CONFIG`, `TIME` | диски, пам'ять, карта, час |
| `NAME` | нова назва сервера |
| `DOWN`, потім `EXIT` | вимкнути й повернутися в DOS |
| `HELP` | усі команди |

- Файли лежать у `C:\NOVAK\SYS`, їх видно і з DOS.
- Команди з `C:\NOVAK\AUTOEXEC.NCF` виконуються при кожному запуску.
- Журнал: `SYS:SYSTEM\SERVER.LOG`.
