---
description: "Усі порти, кабелі та довжини в TactCraft: що до чого під'єднується."
---
Правило одне для всього: **клацни кабелем перший пристрій, потім другий.** Порядок не важливий. Якщо порту немає, спершу постав у корпус карту, яка його дає.

## Типові схеми

**Комп'ютер**

{% include chain.html c="monitor_mono|video_cable:4|pc_case_xt|:3|keyboard_xt" %}

**Два комп'ютери поруч**

{% include chain.html c="pc_case_xt|serial_cable:12|pc_case_xt" %}

**Комп'ютер по радіо**

{% include chain.html c="pc_case_xt|serial_cable:12|radio_modem|coax_cable:32|antenna_yagi" %}

**Мережа:** на обох кінцях термінатори

{% include chain.html c="bnc_terminator||pc_case_xt|network_coax_cable:32|pc_case_xt|network_coax_cable:32|pc_case_xt||bnc_terminator" %}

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

**[Телевізор](tv.html)**

{% include chain.html c="tv_color|av_cable:8|pc_case_xt" %}

**[Колонки](sound.html)**

{% include chain.html c="speakers|audio_cable:4|pc_case_xt" %}

**Принтер**

{% include chain.html c="pc_case_xt|parallel_cable:4|printer_dot_matrix" %}

## До комп'ютера

| Що | Чим | Блоків, до | Що має стояти в корпусі |
|---|---|---|---|
| {% include i.html id="monitor_mono" %} | {% include i.html id="video_cable" %} | 4 | {% include i.html id="card_mda" %} |
| {% include i.html id="monitor_color" %} | {% include i.html id="video_cable" %} | 4 | {% include i.html id="card_cga" %} |
| {% include i.html id="tv_color" %} | {% include i.html id="av_cable" %} | 8 | {% include i.html id="card_cga" %} |
| {% include i.html id="speakers" %} | {% include i.html id="audio_cable" %} | 4 | {% include i.html id="card_sound" %} |
| {% include i.html id="tv_color" %}, звук | {% include i.html id="audio_rca_cable" %} | 4 | {% include i.html id="card_sound" %} |
| {% include i.html id="monitor_ega" %} | {% include i.html id="video_cable" %} | 4 | {% include i.html id="card_ega" %} |
| {% include i.html id="monitor_vga" %} | {% include i.html id="vga_cable" %} | 4 | {% include i.html id="card_vga" %} |
| {% include i.html id="keyboard_xt" %}, {% include i.html id="keyboard_at" %}, {% include i.html id="keyboard_ps2" %} | свій шнур, сама | 3 | нічого |
| {% include i.html id="mouse_ps2" %} | свій шнур, Shift + порожня рука | 3 | нічого |
| {% include i.html id="mouse_serial" %} | свій шнур, Shift + порожня рука | 3 | {% include i.html id="card_serial_at" %} |
| {% include i.html id="printer_dot_matrix" %} | {% include i.html id="parallel_cable" %} | 4 | {% include i.html id="card_parallel" %} |
| {% include i.html id="memory_card_512k" %} | вставити рукою |  | {% include i.html id="card_memory_reader" %} |
| {% include i.html id="kvm_switch" %} | {% include i.html id="kvm_cable" %} | 4 | VGA і гнізда PS/2, тобто 386 або сервер |

Клавіатури й миші свого покоління: які куди, [сказано тут](newer-computers.html#що-з-чим-сумісне).

## До телевізора

| Що | Чим | Блоків, до | Вибрати на телевізорі |
|---|---|---|---|
| {% include i.html id="console_8bit" %} | {% include i.html id="tv_antenna_cable" %} | 32 | **3** канал |
| {% include i.html id="console_8bit" %} | {% include i.html id="av_cable" %} | 8 | вхід **AV**, лише кольоровий |
| ПК із картою {% include i.html id="card_cga" %} | {% include i.html id="av_cable" %} | 8 | вхід **AV**, лише кольоровий |

## До порту COM

Усе це під'єднує {% include i.html id="serial_cable" %}, до **12 блоків**. У комп'ютері має бути {% include i.html id="card_serial" %}, у 286 і 386 підходить і {% include i.html id="card_serial_at" %}.

| Пристрій | Навіщо йому комп'ютер |
|---|---|
| Інший комп'ютер | [передати файл](files.html), карта потрібна в обох |
| {% include i.html id="radio_modem" %} | [зв'язок по радіо](files.html#радіомодемом) |
| {% include i.html id="phone_modem" %} | [дзвінки комп'ютером](modem.html) |
| {% include i.html id="phone_exchange" %} | **без програми не працює**, [Телефони](telephones.html) |
| {% include i.html id="msc_rack" %} | **без програми не працює**, [Мобільна мережа](mobile.html) |
| {% include i.html id="hlr_rack" %}, {% include i.html id="bts_cabinet" %}, {% include i.html id="repeater" %} | лише налаштувати |
| {% include i.html id="spectrum_analyzer" %} | необов'язково, для своїх програм |
| {% include i.html id="ender_archive" %} | [скачати програми](archive.html) |
| {% include i.html id="serial_terminal" %} | друге місце за тим самим комп'ютером |
| {% include i.html id="palmtop_dos" %}, {% include i.html id="portable_floppy_drive" %} | [спільні диски](palmtop.html) |
| {% include i.html id="phone_charger" %} із телефоном | [телефон як модем](palmtop.html#телефон-як-модем), але тут потрібен {% include i.html id="phone_data_cable" %} |

## Мережа, радіо й телефони

| Що під'єднати | До чого | Чим | Блоків, до |
|---|---|---|---|
| Комп'ютер із {% include i.html id="card_ne1000" %} і {% include i.html id="bnc_tee" %} | наступний комп'ютер | {% include i.html id="network_coax_cable" %} | 32 |
| Комп'ютер із {% include i.html id="card_ne2000" %}, {% include i.html id="ender_archive" %}, {% include i.html id="server_rack" %} | {% include i.html id="network_hub" %}, {% include i.html id="network_switch" %} | {% include i.html id="network_utp_cable" %} | 100 |
| Комп'ютер із {% include i.html id="card_wavelan" %} | {% include i.html id="cell_antenna_omni" %}, {% include i.html id="cell_antenna_sector" %}, необов'язково | {% include i.html id="coax_cable" %} | 32 |
| Антена або її щогла | радіомодем, стаціонарна рація, ретранслятор, аналізатор, глушилка | {% include i.html id="coax_cable" %} | 32 |
| Телефон, таксофон, телефонний модем | {% include i.html id="phone_exchange" %} | {% include i.html id="phone_cable" %} | 64 на проміжок |
| {% include i.html id="phone_distribution_box" %} | {% include i.html id="phone_exchange" %} | {% include i.html id="phone_cable_multi" %} | 64 на проміжок |
| Друга станція | {% include i.html id="phone_exchange" %} | {% include i.html id="trunk_cable" %} | 64 на проміжок |
| {% include i.html id="hlr_rack" %}, {% include i.html id="bts_cabinet" %}, {% include i.html id="phone_exchange" %} | {% include i.html id="msc_rack" %} | {% include i.html id="trunk_cable" %} | 64 на проміжок |
| {% include i.html id="cell_antenna_omni" %}, {% include i.html id="cell_antenna_sector" %} | {% include i.html id="bts_cabinet" %} | {% include i.html id="coax_cable" %} | 32 |

## У розетку

З VoltCraft усе, що працює від струму, вмикай [мережевим шнуром](power.html), а дрібні пристрої через [блочок](power.html#дрібні-пристрої-й-блочки), до **3 блоків**. Без VoltCraft цього не треба.

## Гнізда ззаду корпуса

![Карти й кабелі ззаду](../images/ports.png)

Ззаду видно карти, які ти поставив. Наведи на роз'єм, і гра напише, що це.

| Напис | Хто його дає | Що вмикати |
|---|---|---|
| Клавіатура (DIN-5) | материнська плата | клавіатуру |
| MDA (DE-9) | відеокарта MDA | зелений монітор |
| CGA, EGA (DE-9) | відеокарта CGA або EGA | кольоровий монітор свого виду |
| VGA (DE-15) | відеокарта VGA | монітор VGA |
| PS/2 | плата 386 | клавіатуру й мишу |
| COM1, COM2… (DB-25) | кожна карта COM | модеми, станцію, інший комп'ютер |
| LPT1 (DB-25) | карта LPT | принтер |
| Мережа (BNC) | мережева карта | трійник, а в нього кабель і термінатор |
| Мережа (RJ-45) | карта NE2000 | виту пару від хаба |

- **Кілька пристроїв на COM?** Постав ще карту COM: одна карта, один порт. Для BBS на багато дзвінків є {% include i.html id="card_multi_serial" %}. У програмах номер порту пишуть у кінці, наприклад `TERM 2`.
- **COM1 і COM3** не можуть працювати одночасно, так само **COM2 і COM4**. Так було й у справжніх комп'ютерах.

## Як від'єднати

| Що | Як |
|---|---|
| Кабель від корпуса | викрутка по роз'єму ззаду |
| Кабель від монітора | викрутка по монітору |
| Кабелі модема, рації, станції, коробки | викрутка по пристрою, знімає по одному |
| Мережевий шнур | Shift + порожня рука по пристрою |
| Клавіатуру до іншого комп'ютера | Shift + порожня рука по клавіатурі, потім клацни корпус |
