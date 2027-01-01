---
description: "Make a game for the Simeiko, write it on cartridges, sell it."
---
You write a game on a PC in Minecraft, in simple BASIC or in assembler, try it on the television, and then make as many cartridges as you like.

## What you need

| Thing | What for |
|---|---|
| Game Kit floppy | programs and examples, sold by the villager of **Pixelon** from level 4 |
| {% include i.html id="card_parallel" %} | an LPT port in the PC; an XT is enough |
| {% include i.html id="cartridge_dev" %} | to try quickly |
| {% include i.html id="mcu_programmer" %} | to write cartridges for sale |

## The first game

{% include chain.html c="pc_case_xt|parallel_cable:8|console_8bit" %}

1. Put the developer cartridge into the [console](console.html) and connect it to the PC with an LPT cable.
2. Type `install` on the floppy, then:

```
c:
cd \games
game
```

{:start="3"}
3. Press `N`, give the game a name, choose `B` for BASIC.
4. Press `T`. The television shows a ball that the gamepad moves.
5. Press `E`, change one thing, F2, Esc, and `T` again.

{% include steps.html a="kit_cartridge|The developer cartridge;kit_cable|The LPT cable goes into it;kit_try|A game from the PC on the television" %}

## What a game is made of

{% include steps.html a="kit_game|The menu GAME;kit_tiles|P: pictures;kit_tunes|M: music" %}

| Key in the menu | Program | File |
|---|---|---|
| `E` | [EDIT](programs/edit.html): what happens | `MY.BAS` |
| `P` | [TILES](programs/tiles.html): pictures | `MY.TIL` |
| `M` | [TUNES](programs/tunes.html): music and sounds | `MY.SNG` |

`CAVES` is a whole game in [BASIC](programs/gbasic.html): collect coins and keep away from the ghost. `H` in the menu explains all words.

{% include steps.html a="kit_caves|CAVES, written in BASIC;kit_sounds|F8 in TUNES: your own sounds" %}

**Assembler** is harder but faster. The Snake from the village is written in it: `build snake`. `GAMES.TXT` explains it, and `N`, then `A` begins such a game.

## Many cartridges

You need not sit there and write each one.

1. Connect the {% include i.html id="mcu_programmer" text="programmer" %} to another LPT port.
2. Put in a stack of {% include i.html id="eprom_blank" text="blank chips" %}.
3. Press `W` in the menu, type `16` and go away. Without the menu it is `burn my 16`.
4. Craft each chip with an {% include i.html id="cartridge_blank" text="empty cartridge" %}.

{% include steps.html a="kit_chips|Blank chips;kit_burn|It writes alone;kit_terminal|How many are ready" %}

**Without hands:** a hopper with blank chips above, a hopper below takes the finished ones away, and a crafter puts them into cartridges. Type `burn my 255` at once.

**For the pocket console:** a `.GB` file is written the same way, `burn my.gb`, but the chip fits only a {% include i.html id="pocket_cartridge_blank" text="small cartridge" %}.

**The label:** draw a picture `MY.BMP` in [PAINT](programs/paint.html), press `L` in the menu, and the printer makes [stickers for the cartridges](printer.html#stickers-for-cartridges).

## Sharing a game

| How | What others get |
|---|---|
| A cartridge | the game, ready to play |
| Floppy, [network](network.html), [BBS](modem.html) | the file `.NES`, to write themselves |
| [Ender archive](archive.html): `S` in the menu | players of all worlds get it with `repo install`, and its source with `repo source` |

The {% include i.html id="uv_eraser" %} erases chips that nobody needs.

## Games of others

Share and sell only what is yours or what its author allows. The owner of a server can switch writing off: `cartridgeWriting` in the [settings](server.html).

**Files `.nes` from outside** are another thing: the owner of the server puts them into a folder, as written [here](items/cartridge_written.html). This is off at first.
