---
description: "Шафа вишки: дає мобільним телефонам покриття навколо себе."
guides: [mobile]
with: [bts_carrier_module, cell_antenna_omni, cell_antenna_sector, coax_cable, trunk_cable, msc_rack, battery_cabinet]
---
{% include chain.html c="msc_rack|trunk_cable:64|bts_cabinet|coax_cable:32|cell_antenna_omni" %}

1. Увімкни в **трифазну** розетку VoltCraft.
2. Клацни її {% include i.html id="bts_carrier_module" text="модулем несної" %}, хоча б одним.
3. {% include i.html id="coax_cable" text="Антенним кабелем" %} під'єднай антену на щоглі, до трьох на шафу.
4. Магістральним кабелем з'єднай із {% include i.html id="msc_rack" text="комутатором" %}.

- Клацни порожньою рукою: скаже, чого бракує. Клік по дверцятах ще й відчиняє або зачиняє їх.
- Обслуговує **або** GSM, **або** 1G. Міняють через COM: `MODE 1G`.
- Сусіднім вишкам дай різні несні, `CHAN`.
