---
description: "Один монітор, клавіатура й миша на чотири комп'ютери."
guides: [connections, novak]
with: [kvm_cable, monitor_vga, keyboard_ps2, mouse_ps2, server_tower]
---
{% include chain.html c="pc_case_tower|kvm_cable:4|kvm_switch|vga_cable:4|monitor_vga" %}

1. Від'єднай монітор, клавіатуру й мишу від комп'ютера.
2. До кожного комп'ютера проклади {% include i.html id="kvm_cable" %}: клацни коробку, потім корпус.
3. Монітор під'єднай до коробки {% include i.html id="vga_cable" text="кабелем VGA" %}, а клавіатуру й мишу як до комп'ютера.
4. Кнопки **1–4** спереду вибирають комп'ютер.

- Решта комп'ютерів працює далі, просто їх не видно й вони не чують клавіш.
- Лише для 386 і сервера: потрібні VGA та круглі роз'єми PS/2.
- Розетка не потрібна.
