---
heading: "BUILD"
description: "Перетворює текст на асемблері на програму, яку можна запустити."
floppies: [dev]
run: "build hello"
guides: [programming]
programs: [edit, term, repo]
---
```
md c:\asm
copy a:*.* c:\asm
c:
cd \asm
edit hello.asm
build hello
hello
```

Тобто: написав в `EDIT`, зібрав командою `BUILD`, запустив за назвою. Зібрану програму можна копіювати й продавати.

| Приклад | Що це |
|---|---|
| `HELLO` | найменша програма |
| `GUESS` | маленька гра |
| `SWITCH` | власна телефонна станція на COM1 |
| `WINDOW` | вікно з кнопками для Vikna |

На XT великі програми збираються кілька хвилин. `PC.TXT` описує порти комп'ютера.
