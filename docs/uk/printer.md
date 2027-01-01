---
description: "Як під'єднати принтер у TactCraft і друкувати з DOS."
---
{% include chain.html c="pc_case_xt|parallel_cable:4|printer_dot_matrix" %}

1. Постав у корпус {% include i.html id="card_parallel" text="карту LPT" %}.
2. Постав принтер не далі ніж за 4 блоки й увімкни в розетку.
3. Клацни {% include i.html id="parallel_cable" text="кабелем принтера" %} корпус, потім принтер.
4. Клацни принтер пачкою {% include i.html id="printer_paper" text="паперу" %}.

## Друкувати

| Звідки | Як |
|---|---|
| з DOS | `copy letter.txt lpt1` |
| один рядок | `echo Privit>lpt1` |
| з редактора `EDIT` | <kbd>F7</kbd> |

Клацни принтер порожньою рукою, щоб відірвати аркуші. Роздруківку можна читати, передавати й продавати.

`EDIT` є на {% include i.html id="floppy_360k_office" text="дискеті «Офіс»" %}.

## Картинки

Намалюй щось у [PAINT](programs/paint.html) для Vikna і натисни **Print**. Вийде чорно-біло, а з {% include i.html id="printer_ribbon_color" text="кольоровою стрічкою" %} у шести кольорах і чорному. Стрічкою клацають принтер, викрутка її дістає.

{% include steps.html a="label_ribbon|Кольорова стрічка;label_paper|Картинка на папері" %}

## Наліпки на картриджі

1. Клацни принтер {% include i.html id="label_blank" text="чистими наліпками" %}. Тепер він друкує на них, влазить 64.
2. Надрукуй малюнок програмою [LABEL](programs/label.html): `label game.bmp 16 "Moia hra"`. Це 16 наліпок підряд.
3. Клацни порожньою рукою й забери {% include i.html id="label_printed" text="наліпки" %}.
4. На верстаку поєднай наліпку з будь-яким картриджем. Нова лягає замість старої, гра лишається.

{% include steps.html a="label_sticker|Своя наліпка;label_cartridge|На картриджі;label_console|У приставці" %}

Щоб знову друкувати на папері, клацни пачкою паперу. Чисті наліпки повернуться.
