---
heading: "BASIC"
description: "Найпростіша мова: пишеш звичайні слова, і комп'ютер їх виконує. З неї варто почати."
floppies: [dev]
run: "basic snake"
guides: [programming]
programs: [edit, build, repo]
---
Після [встановлення](../programming.html) приклади лежать у `C:\BASIC`.

| Команда | Що робить |
|---|---|
| `basic` | підказка: рядок виконується одразу, `HELP` нагадає команди |
| `basic snake` | запускає `SNAKE.BAS` |
| `basic /c snake` | робить `SNAKE.COM`, який працює й без BASIC. Його можна продати або викласти |

## Своя перша програма

`edit my.bas`, впиши це, збережи клавішею <kbd>F2</kbd>, вийди через <kbd>Esc</kbd> і напиши `basic my`:

```
INPUT "How old are you"; age
IF age < 10 THEN PRINT "Young!" ELSE PRINT "Hello!"
FOR i = 1 TO age
  PRINT "*";
NEXT i
```

Номери рядків не потрібні. Помилився? BASIC назве рядок і скаже, чого там бракує. Програму, яка не зупиняється, перериває <kbd>Ctrl</kbd>+<kbd>C</kbd>.

## Приклади

| Файл | Що це |
|---|---|
| `HELLO` | питає ім'я й вітається |
| `GUESS` | вгадай число |
| `SNAKE` | змійка в кольорі |
| `PICTURE` | малюнок, потрібна карта CGA, EGA або VGA |
| `SWITCH` | власна телефонна станція на COM1 |

## Пристрої з BASIC

Порт відкривається, як файл. Так BASIC говорить зі станцією, модемом, радіомодемом чи аналізатором:

```
OPEN "COM1" AS #1
PRINT #1, "HELP"
DO
  IF LOC(1) > 0 THEN PRINT INPUT$(1, #1);
LOOP UNTIL INKEY$ = CHR$(27)
```

## Варто знати

- Усі слова мови описані у файлі [`BASIC.TXT`](https://github.com/ostapyrih/TactCraft/blob/main/emulator/src/main/dos/dev/basic/basic.txt) на дискеті.
- Числа лише цілі, до 2 147 483 647. Текст до 255 літер.
- Потрібно 256 КБ пам'яті.
- Це не точна копія старих BASIC: чужу програму, можливо, доведеться трохи змінити.
