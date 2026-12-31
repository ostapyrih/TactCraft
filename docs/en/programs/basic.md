---
heading: "BASIC"
description: "The easiest language: you write ordinary words, and the computer does them. Begin with this one."
floppies: [dev]
run: "basic snake"
guides: [programming]
programs: [edit, build, repo]
---
After [installing](../programming.html), the examples are in `C:\BASIC`.

| Command | What it does |
|---|---|
| `basic` | a prompt: a line works at once, `HELP` reminds you of the commands |
| `basic snake` | runs `SNAKE.BAS` |
| `basic /c snake` | makes `SNAKE.COM`, which works without BASIC. Sell it or share it |

## Your first program

`edit my.bas`, write this, save it with <kbd>F2</kbd>, leave with <kbd>Esc</kbd> and type `basic my`:

```
INPUT "How old are you"; age
IF age < 10 THEN PRINT "Young!" ELSE PRINT "Hello!"
FOR i = 1 TO age
  PRINT "*";
NEXT i
```

Lines need no numbers. Made a mistake? BASIC names the line and says what is missing there. <kbd>Ctrl</kbd>+<kbd>C</kbd> stops a program that does not end.

## Examples

| File | What it is |
|---|---|
| `HELLO` | asks for your name and greets you |
| `GUESS` | guess a number |
| `SNAKE` | snake in colour |
| `PICTURE` | a picture, needs a CGA, EGA or VGA card |
| `SWITCH` | a telephone exchange of your own at COM1 |

## Devices from BASIC

A port opens like a file. That is how BASIC talks to an exchange, a modem, a radio modem or a spectrum analyzer:

```
OPEN "COM1" AS #1
PRINT #1, "HELP"
DO
  IF LOC(1) > 0 THEN PRINT INPUT$(1, #1);
LOOP UNTIL INKEY$ = CHR$(27)
```

## Good to know

- All words are in [`BASIC.TXT`](https://github.com/ostapyrih/TactCraft/blob/main/emulator/src/main/dos/dev/basic/basic.txt) on the floppy.
- Numbers are whole, up to 2,147,483,647. A text has up to 255 letters.
- It needs 256 KB of memory.
- It is no exact copy of old BASICs: a program from elsewhere may need small changes.
