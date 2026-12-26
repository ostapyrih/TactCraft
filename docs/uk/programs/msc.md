---
heading: "MSC і VMSC"
description: "Керує мобільною мережею: з'єднує дзвінки й передає SMS. Мережа працює, доки вона запущена."
floppies: [operator]
run: "msc"
with: [msc_rack, bts_cabinet, serial_cable]
guides: [mobile]
programs: [hlr, pbx, term]
---
{% include chain.html c="pc_case_xt|serial_cable:12|msc_rack|trunk_cable:64|bts_cabinet|coax_cable:32|cell_antenna_omni" %}

1. Під'єднай комутатор до **COM1**.
2. `a:`, `install`, `c:`, а тоді `msc`.

| Команда | Що робить |
|---|---|
| `LIST` | хто зараз говорить |
| `STATUS` | що під'єднано до комутатора |
| `FIND 5001` | чи доступний абонент |
| `FWD 5001 5002` | переадресувати, `FWD 5001 -` скасувати |
| `SAVE` | запам'ятати |
| `EXIT` | вийти, мережа зупиниться |

- **Номери** роздає не вона, а `HLR`.
- **`VMSC`** те саме у вікні Vikna. Налаштування спільні.
- Дзвінки й SMS записуються у `MSC.LOG`.
