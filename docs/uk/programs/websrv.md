---
heading: "WEBSRV"
description: "Показує сторінки з цього комп'ютера всій мережі."
floppies: [net]
run: "websrv"
with: [card_ne1000, card_ne2000, card_wavelan]
guides: [sites, network]
programs: [mozaika, edit, net]
---
Спершу {% include p.html id="net" %}. Сторінки лежать у `C:\WEB`, перша зветься `INDEX.HTM`. Приклад там уже є.

| Команда | Що робить |
|---|---|
| `WEBSRV` | показує `C:\WEB` |
| `WEBSRV D:\SHOP` | показує іншу папку |
| `WEBSRV C:\WEB 8080` | на іншому порту, адреса тоді `192.168.1.5:8080` |

- На екрані видно, хто що дивиться. <kbd>Esc</kbd> закінчує.
- Сторінки доступні, **лише поки програма працює**, і комп'ютер у цей час нічого іншого не робить.
- Обслуговує одного глядача за раз. Гостьової книги й замовлень не приймає. Для цього є {% include p.html id="novakserver" text="сервер Novak" %}.
