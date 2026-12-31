BORSHLAND PROGRAMMING KIT

Install it on disk C: go to the floppy and type INSTALL.

BASIC IS THE EASY WAY

    cd \basic
    basic snake         a game. EDIT SNAKE.BAS shows how it is made
    edit my.bas         write a program of your own
    basic my            run it
    basic /c my         make MY.COM, for computers without BASIC

BASIC.TXT has all its words.

THE ASSEMBLER makes the smallest and fastest programs

    cd \asm
    edit hello.asm      write a program
    build hello         make hello.com of it
    hello               run it

Without a disk C: this floppy works, too, but it is protected. Make a copy
with DISKCOPY and work on that.

On the floppy:

  EDIT.COM      the editor; F1 shows its keys
  BASIC.COM     BASIC, by Hayloft Software
  *.BAS         programs in BASIC: HELLO, GUESS, SNAKE, PICTURE, and SWITCH,
                which runs a telephone exchange at COM1
  TINYASM.EXE   the assembler, by Oscar Toledo G. (see LICENSE)
  BUILD.BAT     calls it
  HELLO.ASM     the smallest program
  WINDOW.ASM    a window with buttons, for MidSoft Vikna
  VIKNA.INC     what Vikna can do for your programs
  GUESS.ASM     a small game
  SWITCH.ASM    runs a telephone exchange at COM1
  COMPORT.INC   a serial port for your own programs
  REPO.COM      keeps your program on GitHub, for all worlds: see REPO.TXT
  VREPO.COM     the same as a window for MidSoft Vikna
  PC.TXT        the calls and ports of this computer
  EXCHANGE.TXT  what a telephone exchange understands
  MODEM.TXT     what a telephone modem understands

The assembler is a little particular:

  numbers are written 100 or 0x64, not 64h
  the register comes first: [bx+table], not [table+bx]
  it knows JNB, but not JAE
  a conditional jump reaches 127 bytes, JMP goes everywhere

It takes its time: SWITCH.ASM needs MINUTES on an XT.
