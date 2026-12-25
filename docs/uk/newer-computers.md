---
description: "Комп'ютери 286 і 386 у TactCraft: деталі, що з чим сумісне, миша, дисководи."
---
Після XT прийшли **286** і **386**. Вони швидші, кольоровіші й мають мишу. Складають їх так само, як [перший комп'ютер](first-computer.html), але деталі **свої**.

![386 у вежі та 286 поруч](../images/eras.png)

## Три покоління

| | XT | 286 | 386 |
|---|---|---|---|
| Корпус | {% include i.html id="pc_case_xt" %} | {% include i.html id="pc_case_at" %} | {% include i.html id="pc_case_tower" %} |
| Плата | {% include i.html id="motherboard_xt" %} | {% include i.html id="motherboard_286" %} | {% include i.html id="motherboard_386" %} |
| Процесор | {% include i.html id="cpu_8086" %} | {% include i.html id="cpu_286" %} | {% include i.html id="cpu_386" %} |
| Пам'ять, 4 місця | {% include i.html id="ram_64k" %}, {% include i.html id="ram_256k" %} | {% include i.html id="ram_sipp_256k" %}, {% include i.html id="ram_sipp_1mb" %} | {% include i.html id="ram_simm_1mb" %}, {% include i.html id="ram_simm_4mb" %} |
| Живлення | {% include i.html id="psu_xt_63w" %}, {% include i.html id="psu_xt_130w" %} | {% include i.html id="psu_at_200w" %} | {% include i.html id="psu_at_250w" %} |
| Відеокарта | {% include i.html id="card_mda" %}, {% include i.html id="card_cga" %} | {% include i.html id="card_ega" %} | {% include i.html id="card_vga" %} |
| Карта дисків | {% include i.html id="card_floppy_xt" %}, {% include i.html id="card_mfm_xt" %} | {% include i.html id="card_disk_at" %} | {% include i.html id="card_ide" %} |
| Дисковод | {% include i.html id="floppy_drive_360k" %} | {% include i.html id="floppy_drive_1200k" %}, {% include i.html id="floppy_drive_720k" %} | {% include i.html id="floppy_drive_1440k" %} |
| Жорсткий диск | {% include i.html id="hard_drive_mfm_20mb" %} | {% include i.html id="hard_drive_mfm_40mb" %} | {% include i.html id="hard_drive_ide_100mb" %} |
| Монітор | {% include i.html id="monitor_mono" %}, {% include i.html id="monitor_color" %} | {% include i.html id="monitor_ega" %} | {% include i.html id="monitor_vga" %} |
| Клавіатура | {% include i.html id="keyboard_xt" %} | {% include i.html id="keyboard_at" %} | {% include i.html id="keyboard_ps2" %} |
| Миша | немає | {% include i.html id="mouse_serial" %} | {% include i.html id="mouse_ps2" %} |
| Найбільше пам'яті | 640 КБ | 4 МБ | 16 МБ |
| Оболонка | [Otaman Commander](software.html#оболонки) | [Vikna 2](software.html#оболонки) | [Vikna 3](software.html#оболонки) |

Карта {% include i.html id="card_disk_at" %} працює і з дисководами, і з диском, так само {% include i.html id="card_ide" %}. Окремого контролера дискет їм не треба.

## Що з чим сумісне

- **Плата, процесор, пам'ять і жорсткий диск** підходять лише до свого покоління.
- **Карти:** у 286 і 386 шість довгих слотів і два короткі. Коротка карта від XT підходить до довгого слота, а довга до XT не влізе.
- **Дисководи:** старіший підходить до новішого корпуса, навпаки ні.
- **Клавіатура:** {% include i.html id="keyboard_at" %} підходить і до 386, {% include i.html id="keyboard_ps2" %} лише до 386.
- **Монітор** розуміє лише свою карту: EGA з EGA, VGA з VGA.

> Наші програми продаються на дискетах **5,25" 360 КБ**. Їх читають дисководи 360 КБ і 1,2 МБ. Постав один такий у 386: сам лише дисковод 3,5" їх не прочитає.
{: .warn}

## Дискети

| Дискета | Дисковод, що її читає |
|---|---|
| {% include i.html id="floppy_360k_blank" %} | 360 КБ, 1,2 МБ |
| {% include i.html id="floppy_1200k_blank" %} | 1,2 МБ |
| {% include i.html id="floppy_720k_blank" %} | 720 КБ, 1,44 МБ |
| {% include i.html id="floppy_1440k_blank" %} | 1,44 МБ |

Порожню спершу відформатуй, наприклад `FORMAT B:`.

## Миша

1. Постав мишу не далі ніж за **3 блоки** від комп'ютера.
2. <kbd>Shift</kbd> + права кнопка порожньою рукою бере її штекер. Потім клацни корпус.
3. У DOS напиши `MOUSE`. Драйвер лежить на дискеті Vikna.
4. Відкрий екран і **клацни по ньому**: тепер миша керує комп'ютером. Середня кнопка відпускає.

| Миша | Куди | Для чого |
|---|---|---|
| {% include i.html id="mouse_serial" %} | порт COM | 286, а з картою COM і 386 |
| {% include i.html id="mouse_ps2" %} | кругле гніздо | лише 386 |

Миша на COM **займає порт**, модему потрібен інший. `MOUSE` перевіряє COM1 і COM2.

## Маленькі й великі COM-порти

У {% include i.html id="card_serial_at" %} порт на 9 контактів, а у {% include i.html id="card_serial" %} на 25. Якщо штекер не лізе, поклади в інвентар {% include i.html id="adapter_db25_de9" %} і клацни ще раз: він вставиться сам.

## Швидкість

286 приблизно в 4 рази швидший за XT, 386 приблизно в 12. На сервері 386 тому й дорожчий: власник може [зменшити швидкість](server.html).
