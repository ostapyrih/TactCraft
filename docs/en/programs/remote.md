---
heading: "REMOTE"
description: "Gives a terminal the same DOS prompt that the screen of the computer has."
floppies: [comm]
run: "remote com1"
with: [serial_terminal, serial_cable]
guides: [novak]
programs: [comm]
---
{% include chain.html c="serial_terminal|serial_cable:12|pc_case_xt" %}

- You can type here and there: both screens show the same.
- The port is COM1 to COM4, for example `remote com2`. The speed is 9600.
- It stays until the computer restarts. To start it each time, add `REMOTE COM1` to `C:\FDAUTO.BAT`.
- **Not for every program:** `EDIT`, Otaman and Vikna draw on the screen of the computer itself, so the terminal does not show them.
- Another computer can take the place of the terminal, start {% include p.html id="comm" %} there.
