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

Друкується лише текст, картинки ні. `EDIT` є на {% include i.html id="floppy_360k_office" text="дискеті «Офіс»" %}.
