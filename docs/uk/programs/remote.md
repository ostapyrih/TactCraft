---
heading: "REMOTE"
description: "Дає терміналу той самий командний рядок DOS, що й на екрані комп'ютера."
floppies: [comm]
run: "remote com1"
with: [serial_terminal, serial_cable]
guides: [novak]
programs: [comm]
---
{% include chain.html c="serial_terminal|serial_cable:12|pc_case_xt" %}

- Можна друкувати і там, і тут: обидва екрани показують одне й те саме.
- Порт від COM1 до COM4, наприклад `remote com2`. Швидкість 9600.
- Діє, доки комп'ютер не перезапустять. Щоб вмикалася сама, допиши `REMOTE COM1` у `C:\FDAUTO.BAT`.
- **Не для всіх програм:** `EDIT`, Otaman і Vikna малюють просто на екрані комп'ютера, тож термінал їх не покаже.
- Працює і з іншим комп'ютером замість термінала, на ньому запусти {% include p.html id="comm" %}.
