---
heading: "BBS and VBBS"
description: "Your own notice board: others call by modem, leave messages and exchange files."
floppies: [bbs]
run: "bbs"
with: [phone_modem, serial_cable]
guides: [modem]
programs: [comm, xfer, pbx]
---
{% include chain.html c="pc_case_xt|serial_cable:12|phone_modem|phone_cable:64|phone_exchange" %}

1. `a:`, `install`, `c:` and then `bbs`. It answers calls by itself.
2. Write your greeting into `BBS.TXT` and put files for callers into the directory `FILES` next to the program, for example `C:\FREEDOS\FILES`.
3. Give the number of your modem to your friends. They call with `COMM`.

| The caller presses | And gets |
|---|---|
| <kbd>R</kbd>, <kbd>L</kbd>, <kbd>P</kbd> | read, list or write messages |
| <kbd>F</kbd>, <kbd>D</kbd>, <kbd>U</kbd> | list, download or upload files |
| <kbd>W</kbd> | who calls here |
| <kbd>G</kbd> | goodbye |

- At the computer itself: <kbd>L</kbd> logs you in, <kbd>K</kbd> in the menu deletes a message, <kbd>Esc</kbd> stops the BBS.
- **Several callers at once:** each needs a modem, a number and a port. `bbs 1 5 6 7` answers at four, up to eight lines are possible. Ports from COM5 on are on the {% include i.html id="card_multi_serial" %}.
- `VBBS` takes one caller at a time.
- **`VBBS`** is the same in a window of Vikna. They share users, messages and files.
