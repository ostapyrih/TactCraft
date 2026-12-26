---
heading: "PBX and VPBX"
description: "Runs a telephone exchange: dial tone, calls and numbers. Without it the telephones are silent."
floppies: [pbx]
run: "pbx"
with: [phone_exchange, serial_cable]
guides: [telephones]
programs: [msc, term]
---
{% include chain.html c="pc_case_xt|serial_cable:12|phone_exchange|phone_cable:64|phone_rotary" %}

1. Connect the exchange to COM1.
2. `a:`, `install`, `c:` and then `pbx`. The telephones work **as long as the program runs**.
3. Line 1 has the number 101, line 24 has 124.

| Command | What it does |
|---|---|
| `LIST` | the lines and who talks |
| `NUM 3 200` | line 3 gets the number 200 |
| `FWD 101 102` | calls for 101 go to 102, `FWD 101 -` stops that |
| `BAR 105`, `UNBAR 105` | forbid calls from a number, allow them |
| `MOB 5` | the digit that mobile numbers begin with |
| `SAVE` | remember it |
| `EXIT` | leave; the telephones go silent |

- **Two exchanges:** `pbx 12`, one at COM1, the other at COM2.
- **`VPBX`** is the same in a window of Vikna: <kbd>F2</kbd> number, <kbd>F3</kbd> forward, <kbd>F4</kbd> bar, <kbd>F5</kbd> save. They share their settings.
- Calls are written to `PBX.LOG`.

![VPBX](../../images/vikna-pbx.png)
