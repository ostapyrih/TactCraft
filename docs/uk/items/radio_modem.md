---
description: "З'єднує комп'ютери по радіо: листування й файли на відстані, без кабелю."
guides: [files, connections, network]
with: [serial_cable, coax_cable, antenna_whip, antenna_yagi, card_serial]
---
{% include chain.html c="pc_case_xt|serial_cable:12|radio_modem|coax_cable:32|antenna_yagi" %}

1. Якщо стоїть VoltCraft, увімкни його через [блочок на 12 В](../power.html#дрібні-пристрої-й-блочки).
2. Кабель COM до комп'ютера, {% include i.html id="coax_cable" text="антенний кабель" %} до антени.
3. Те саме зроби на другому кінці.
4. У `TERM` дай обом різні позивні й однакову частоту: `MYCALL BAZA`, `FREQ 144.8`.

- Працює на **144–146 МГц**. Рації на цій частоті чують його писк.
- Голосу не передає, для голосу є [рації](../walkies.html).
- Кнопка спереду вимикає його й вмикає.
- Клацни порожньою рукою повз кнопку: покаже частоту, швидкість і чи є антена.
