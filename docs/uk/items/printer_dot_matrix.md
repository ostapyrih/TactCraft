---
description: "Матричний принтер: друкує текст із комп'ютера на папір."
guides: [printer]
with: [card_parallel, parallel_cable, printer_paper, printout]
---
{% include chain.html c="pc_case_xt|parallel_cable:4|printer_dot_matrix" %}

1. Увімкни в розетку й під'єднай {% include i.html id="parallel_cable" text="кабелем принтера" %} до корпуса з {% include i.html id="card_parallel" %}.
2. Клацни його {% include i.html id="printer_paper" text="папером" %}.
3. Надрукуй: `copy letter.txt lpt1`, а в `EDIT` натисни <kbd>F7</kbd>.
4. Клацни порожньою рукою, щоб відірвати {% include i.html id="printout" text="аркуші" %}.

Друкує лише текст, картинки ні.
