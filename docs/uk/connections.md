---
description: "Усі порти, кабелі та довжини в TactCraft: що до чого під'єднується."
---
Правило одне для всього: **клацни кабелем перший пристрій, потім другий.** Порядок не важливий. Якщо порту немає, спершу постав у корпус карту, яка його дає.

## Уся таблиця

| Що під'єднати | До чого | Чим | Довжина | Що має стояти в корпусі |
|---|---|---|---|---|
| {% include i.html id="monitor_mono" %} | комп'ютер | {% include i.html id="video_cable" %} | 4 | {% include i.html id="card_mda" %} |
| {% include i.html id="monitor_color" %} | комп'ютер | {% include i.html id="video_cable" %} | 4 | {% include i.html id="card_cga" %} |
| {% include i.html id="keyboard_xt" %} | комп'ютер | свій шнур, сама | 3 | нічого |
| {% include i.html id="keyboard_at" %} | 286, 386 | свій шнур, сама | 3 | нічого |
| {% include i.html id="keyboard_ps2" %} | 386 | свій шнур, сама | 3 | нічого |
| {% include i.html id="mouse_ps2" %} | 386 | свій шнур, Shift + порожня рука | 3 | нічого |
| {% include i.html id="mouse_serial" %} | комп'ютер | свій шнур, Shift + порожня рука | 3 | {% include i.html id="card_serial_at" %} |
| {% include i.html id="monitor_ega" %} | комп'ютер | {% include i.html id="video_cable" %} | 4 | {% include i.html id="card_ega" %} |
| {% include i.html id="monitor_vga" %} | комп'ютер | {% include i.html id="vga_cable" %} | 4 | {% include i.html id="card_vga" %} |
| Інший комп'ютер | комп'ютер | {% include i.html id="serial_cable" %} | 12 | {% include i.html id="card_serial" %} в обох |
| {% include i.html id="radio_modem" %} | комп'ютер | {% include i.html id="serial_cable" %} | 12 | {% include i.html id="card_serial" %} |
| {% include i.html id="phone_modem" %} | комп'ютер | {% include i.html id="serial_cable" %} | 12 | {% include i.html id="card_serial" %} |
| {% include i.html id="phone_exchange" %} | комп'ютер | {% include i.html id="serial_cable" %} | 12 | {% include i.html id="card_serial" %} |
| {% include i.html id="repeater" %} | комп'ютер, лише для налаштування | {% include i.html id="serial_cable" %} | 12 | {% include i.html id="card_serial" %} |
| {% include i.html id="spectrum_analyzer" %} | комп'ютер, необов'язково | {% include i.html id="serial_cable" %} | 12 | {% include i.html id="card_serial" %} |
| {% include i.html id="palmtop_dos" %} | комп'ютер або модем | {% include i.html id="serial_cable" %} | 12 | {% include i.html id="card_serial" %} |
| {% include i.html id="portable_floppy_drive" %} | кишеньковий або звичайний комп'ютер | {% include i.html id="serial_cable" %} | 12 | {% include i.html id="card_serial" %} |
| {% include i.html id="memory_card_512k" %} | кишеньковий або щілина ззаду комп'ютера | вставити рукою | | {% include i.html id="card_memory_reader" %} |
| {% include i.html id="phone_charger" %} із телефоном | комп'ютер | {% include i.html id="phone_data_cable" %} | 12 | {% include i.html id="card_serial" %} |
| {% include i.html id="printer_dot_matrix" %} | комп'ютер | {% include i.html id="parallel_cable" %} | 4 | {% include i.html id="card_parallel" %} |
| Комп'ютер у [мережі](network.html) | наступний комп'ютер | {% include i.html id="network_coax_cable" %} | 32 | {% include i.html id="card_ne1000" %} і {% include i.html id="bnc_tee" %} на її порту |
| Комп'ютер із {% include i.html id="card_ne2000" %} | {% include i.html id="network_hub" %}, {% include i.html id="network_switch" %} | {% include i.html id="network_utp_cable" %} | 100 | {% include i.html id="card_ne2000" %} |
| Антена або її щогла | радіопристрій | {% include i.html id="coax_cable" %} | 32 | |
| Телефон, таксофон, телефонний модем | {% include i.html id="phone_exchange" %} | {% include i.html id="phone_cable" %} | 64 на проміжок | |
| {% include i.html id="phone_distribution_box" %} | {% include i.html id="phone_exchange" %} | {% include i.html id="phone_cable_multi" %} | 64 на проміжок | |
| Друга станція | {% include i.html id="phone_exchange" %} | {% include i.html id="trunk_cable" %} | 64 на проміжок | |
| {% include i.html id="msc_rack" %} | комп'ютер | {% include i.html id="serial_cable" %} | 12 | {% include i.html id="card_serial" %} |
| {% include i.html id="hlr_rack" %} | комп'ютер, лише для налаштування | {% include i.html id="serial_cable" %} | 12 | {% include i.html id="card_serial" %} |
| {% include i.html id="hlr_rack" %}, {% include i.html id="bts_cabinet" %}, {% include i.html id="phone_exchange" %} | {% include i.html id="msc_rack" %} | {% include i.html id="trunk_cable" %} | 64 на проміжок | |
| {% include i.html id="cell_antenna_omni" %}, {% include i.html id="cell_antenna_sector" %} | {% include i.html id="bts_cabinet" %} | {% include i.html id="coax_cable" %} | 32 | |
| Комп'ютер, монітор і все інше від мережі | розетка VoltCraft | [мережевий шнур](power.html) | 3 | |

## Типові схеми

**Комп'ютер**

{% include chain.html c="monitor_mono|video_cable:4|pc_case_xt|:3|keyboard_xt" %}

**Два комп'ютери поруч**

{% include chain.html c="pc_case_xt|serial_cable:12|pc_case_xt" %}

**Комп'ютер по радіо**

{% include chain.html c="pc_case_xt|serial_cable:12|radio_modem|coax_cable:32|antenna_yagi" %}

**Мережа:** на обох кінцях термінатори

{% include chain.html c="bnc_terminator|pc_case_xt|network_coax_cable:32|pc_case_xt|network_coax_cable:32|pc_case_xt|bnc_terminator" %}

**Телефони**

{% include chain.html c="pc_case_xt|serial_cable:12|phone_exchange|phone_cable:64|phone_rotary" %}

**Телефон далеко**

{% include chain.html c="phone_exchange|phone_cable:64|phone_pole_top|phone_cable:64|phone_junction_box|phone_cable:64|phone_desk" %}

**Комп'ютер телефоном**

{% include chain.html c="pc_case_xt|serial_cable:12|phone_modem|phone_cable:64|phone_exchange" %}

**Ретранслятор:** спершу антена приймання, потім передавання

{% include chain.html c="antenna_whip|coax_cable:32|repeater|coax_cable:32|antenna_whip" %}

**[Мобільна мережа](mobile.html)**

{% include chain.html c="pc_case_xt|serial_cable:12|msc_rack|trunk_cable:64|bts_cabinet|coax_cable:32|cell_antenna_omni" %}

**Принтер**

{% include chain.html c="pc_case_xt|parallel_cable:4|printer_dot_matrix" %}

## Гнізда ззаду корпуса

![Карти й кабелі ззаду](../images/ports.png)

Ззаду видно карти, які ти поставив. Наведи на роз'єм, і гра напише, що це.

| Напис | Хто його дає | Що вмикати |
|---|---|---|
| Клавіатура (DIN-5) | материнська плата | клавіатуру |
| MDA (DE-9) | відеокарта MDA | зелений монітор |
| CGA (DE-9) | відеокарта CGA | кольоровий монітор |
| COM1, COM2… (DB-25) | кожна карта COM | модеми, станцію, інший комп'ютер |
| LPT1 (DB-25) | карта LPT | принтер |
| Мережа (BNC) | мережева карта | трійник, а в нього кабель і термінатор |

- **Кілька пристроїв на COM?** Постав ще карту COM: одна карта, один порт. У програмах номер порту пишуть у кінці, наприклад `TERM 2`.
- **COM1 і COM3** не можуть працювати одночасно, так само **COM2 і COM4**. Так було й у справжніх комп'ютерах.

## Як від'єднати

| Що | Як |
|---|---|
| Кабель від корпуса | викрутка по роз'єму ззаду |
| Кабель від монітора | викрутка по монітору |
| Кабелі модема, рації, станції, коробки | викрутка по пристрою, знімає по одному |
| Мережевий шнур | Shift + порожня рука по пристрою |
| Клавіатуру до іншого комп'ютера | Shift + порожня рука по клавіатурі, потім клацни корпус |
