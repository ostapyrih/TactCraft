---
description: "Хаб: з'єднує до шести комп'ютерів у мережу, кожен своїм кабелем."
guides: [network]
with: [network_utp_cable, card_ne2000, network_coax_cable]
---
{% include chain.html c="pc_case_at|network_utp_cable:100|network_hub|network_utp_cable:100|pc_case_tower" %}

1. Якщо стоїть VoltCraft, увімкни його через [блочок на 12 В](../power.html#дрібні-пристрої-й-блочки).
2. Клацни {% include i.html id="network_utp_cable" text="витою парою" %} карту комп'ютера, потім гніздо хаба.
3. Клацни хаб порожньою рукою: він скаже, скільки гнізд зайнято.

- Є й порт для коаксіалу, тож стара мережа з'єднається з новою.
- Хаби можна з'єднувати, до **чотирьох** у ряд і без кілець.
- 10 Мбіт на всіх, цього вистачає десяткам комп'ютерів. Для великої мережі є {% include i.html id="network_switch" text="комутатор" %}.
