---
description: "Мережева карта для XT: спільні файли й чат між комп'ютерами на одному кабелі."
guides: [network]
with: [bnc_tee, network_coax_cable, bnc_terminator, floppy_360k_net]
---
{% include chain.html c="bnc_terminator||pc_case_xt|network_coax_cable:32|pc_case_xt||bnc_terminator" %}

1. Постав по карті в кожен комп'ютер.
2. На її порт ззаду встав {% include i.html id="bnc_tee" text="трійник" %}, а до нього кабель.
3. На обох кінцях лінії постав {% include i.html id="bnc_terminator" text="термінатори" %}.
4. Встанови програми з дискети {% include i.html id="floppy_360k_net" %}.

Коротка карта, підходить і до 286 та 386. Бере 5 Вт.
