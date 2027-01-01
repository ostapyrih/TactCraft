PIXELON GAME KIT: games for the Simeiko console

Install it on disk C: go to the floppy and type INSTALL. Then:

    c:
    cd \games
    game

GAME shows your games and calls everything else with one key. Press N for a
new game, give it a name and choose BASIC. T plays it on a developer cartridge.

Without a disk C: make a copy of this floppy with DISKCOPY and work on that.

WITHOUT THE MENU

    copy hello.bas my.bas
    edit my.bas         what happens. GBASIC.TXT explains every word
    tiles my            the pictures
    tunes my            the music and the sounds
    gbasic my           makes the cartridge MY.NES
    try my              plays it at once
    burn my 5           writes five chips in the chip programmer
    label my.bmp 5      prints five stickers for the cartridges
    share my            puts it on GitHub, for all worlds
    repo install cave   a game by somebody else, ready for TRY and BURN
    repo source cave    how it is made: then GAME opens it

Assembler is harder, but games in it are fast: BUILD SNAKE makes the snake that
is sold in the village. GAMES.TXT explains it.

WHAT YOU NEED

  TRY   a developer cartridge in the console, and an LPT cable from it to
        this computer
  BURN  a chip programmer, connected with an LPT cable, and blank chips.
        A written chip and an empty cartridge make a cartridge.
        BURN MY 16 writes 16 chips one after another: hoppers can bring the
        blank ones and take the others away. BURN /R MY reads a chip.
  LABEL a printer with blank labels, and a picture MY.BMP: Paintbrush of Vikna
        paints it. A sticker and a cartridge make a cartridge with a sticker.
        LABEL MY.BMP 5 My game prints that name. /B is for a black ribbon.
  SHARE, REPO  an ender archive. Only SHARE needs an account at GitHub, too:
        see REPO.TXT

THE FILES

  GAME.COM      the menu
  GBASIC.COM    BASIC for the console
  TILES.COM     draws pictures. Needs a CGA, EGA or VGA card
  TUNES.COM     writes music and sounds
  EDIT.COM      the editor
  TRY.COM       sends a game to a developer cartridge
  BURN.COM      writes chips, reads them
  LABEL.COM     prints stickers
  ASM65.COM     the assembler for the processor of the console
  REPO.COM      shares your game: SHARE.BAT calls it
  HELLO.BAS     a small game, to begin with
  CAVES.*       a whole game in BASIC
  SNAKE.*       a whole game in assembler
  EMPTY.*       a small one in assembler
  LIBRARY.INC, HARDWARE.INC   what assembler games use
