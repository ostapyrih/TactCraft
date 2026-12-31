PIXELON GAME KIT: games for the Simeiko console

Install it on disk C: go to the floppy and type INSTALL. Then:

    cd \games
    build snake         makes SNAKE.NES from SNAKE.ASM
    try snake           plays it at once on a developer cartridge
    burn snake 5        writes five chips in the chip programmer

Without a disk C: make a copy of this floppy with DISKCOPY and work on that.

YOUR OWN GAME

    copy empty.asm my.asm
    copy empty.til my.til
    edit my.asm         what happens
    edit my.til         the pictures, as rows of . 1 2 3
    build my
    try my

GAMES.TXT explains the console and what LIBRARY.INC does for you.

WHAT YOU NEED

  TRY   a developer cartridge in the console, and an LPT cable from it to
        this computer
  BURN  a chip programmer, connected with an LPT cable, and blank chips.
        A written chip and an empty cartridge make a cartridge.
        BURN MY 16 writes 16 chips one after another: hoppers can bring the
        blank ones and take the others away. BURN /R MY reads a chip.

THE FILES

  ASM65.COM     the assembler for the processor of the console
  TRY.COM       sends a game to a developer cartridge
  BURN.COM      writes chips, reads them
  EDIT.COM      the editor
  BUILD.BAT     calls ASM65
  LIBRARY.INC   gamepads, title, scores, music, sounds
  SNAKE.*       the game that is sold in the village, to learn from
  EMPTY.*       a smiling face that walks, to begin with
  REPO.COM      shares your game with all worlds: see REPO.TXT
