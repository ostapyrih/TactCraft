---
description: "Ендер-архів: тут лежать програми гравців, твого світу й усіх інших. Їх можна скачати або викласти свою."
guides: [archive, modem, files, network]
with: [serial_cable, network_utp_cable, phone_modem, radio_modem, network_hub]
---
{% include chain.html c="ender_archive|serial_cable:12|pc_case_xt" %}

1. Якщо стоїть VoltCraft, увімкни його через [блочок на 16 В](../power.html#дрібні-пристрої-й-блочки).
2. З'єднай {% include i.html id="serial_cable" %} з комп'ютером, запусти {% include p.html id="comm" %} і натисни **Enter**: з'явиться меню.
3. `list` покаже, що є, `get snake` скачає програму: далі **Alt+R**.

- **У мережу:** {% include i.html id="network_utp_cable" %} до хаба, а на комп'ютері `ftp 192.168.1.250`.
- **Телефоном або по радіо:** замість комп'ютера з'єднай {% include i.html id="phone_modem" %} чи {% include i.html id="radio_modem" %}. Біля комп'ютера потрібен [другий такий](../archive.html#по-радіо).
- Клацни архів порожньою рукою: він скаже, що до нього під'єднано, свою адресу й скільки в ньому програм.
- Усі архіви світу мають один спільний список. Зламаєш блок, програми гравців лишаться, а скачане з GitHub (до 16 МБ) забудеться.
