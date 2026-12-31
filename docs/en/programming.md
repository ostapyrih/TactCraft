---
description: "Writing your own programs for the computers and devices of TactCraft."
---
The computer in this mod is real: it runs the machine code of an 8086. You can write programs of your own and run others that were made for DOS on an XT.

## Install it

Buy the {% include i.html id="floppy_360k_dev" text="Programming floppy" %} from the Borshland programmer, put it into A: and type:

```
a:
install
c:
```

It has two languages:

| | {% include p.html id="basic" %} | Assembler, {% include p.html id="build" %} |
|---|---|---|
| **For whom** | you have never programmed | you need the fastest and smallest |
| **Try it** | `cd \basic`, `basic snake` | `cd \asm`, `build hello`, `hello` |
| **See how it is made** | `edit snake.bas` | `edit hello.asm` |
| **Finished program** | `basic /c snake` makes `SNAKE.COM` | a `.COM` at once |

The help is next to them: `BASIC.TXT` for the language, `PC.TXT` for the ports of the computer. For windows in Vikna there is only the assembler for now, see `WINDOW`.

## Share a program

Copy it to a floppy, put it into an [ender archive](archive.html), or send it to GitHub with {% include p.html id="repo" %}, and all worlds see it.

## Controlling devices

Everything on a COM port talks in plain text at 9600 baud. Try it by hand with `TERM` first, then write the program.

| Device | Example | Description |
|---|---|---|
| Telephone exchange | `RING 7`, `CONNECT 3 7` | [exchange.txt](https://github.com/ostapyrih/TactCraft/blob/main/emulator/src/main/dos/exchange.txt) |
| Telephone modem | `ATDT102`, `ATA` | [modem.txt](https://github.com/ostapyrih/TactCraft/blob/main/emulator/src/main/dos/modem.txt) |
| Radio modem | `MYCALL`, `FREQ`; it has a KISS mode | `HELP` in `TERM` |
| Repeater | `FREQ 438.65`, `STATUS` | `HELP` in `TERM` |
| Spectrum analyser | `SCAN`, `PEAK` | `HELP` in `TERM` |

The sources of all our programs are open: [emulator/src/main/dos](https://github.com/ostapyrih/TactCraft/tree/main/emulator/src/main/dos).
