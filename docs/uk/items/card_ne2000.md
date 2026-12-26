---
description: "Мережева карта для 286 і 386: працює і через хаб, і зі старим коаксіалом."
guides: [network, newer-computers]
with: [network_hub, network_utp_cable, bnc_tee, floppy_360k_net]
---
{% include chain.html c="pc_case_at|network_utp_cable:100|network_hub|network_utp_cable:100|pc_case_tower" %}

- Має **два гнізда**: для {% include i.html id="network_utp_cable" text="витої пари" %} і для {% include i.html id="network_coax_cable" text="коаксіалу" %}.
- Найпростіше з {% include i.html id="network_hub" text="хабом" %}: трійники й термінатори не потрібні.
- Програми ті самі, з дискети {% include i.html id="floppy_360k_net" %}. Бере 4 Вт.
