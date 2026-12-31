---
description: "Make a game for the Simeiko, write it on cartridges, sell it."
---
> The game kit comes with version 0.19.0.
{: .warn}

You write a game on a PC in Minecraft, try it on the television, and then make as many cartridges as you like.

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
copy empty.* my.*
edit my.asm
build my
try my
```

`EMPTY` is a smile that walks. Change one thing, build it, look at it. `SNAKE.ASM` is the whole Snake, and `GAMES.TXT` explains the rest.

{% include steps.html a="kit_cartridge|The developer cartridge;kit_cable|The LPT cable goes into it;kit_try|A game from the PC on the television" %}

## Many cartridges

You need not sit there and write each one.

1. Connect the {% include i.html id="mcu_programmer" text="programmer" %} to another LPT port.
2. Put in a stack of {% include i.html id="eprom_blank" text="blank chips" %}.
3. Type `burn my 16` and go away.
4. Craft each chip with an {% include i.html id="cartridge_blank" text="empty cartridge" %}.

{% include steps.html a="kit_chips|Blank chips;kit_burn|It writes alone;kit_terminal|How many are ready" %}

**Without hands:** a hopper with blank chips above, a hopper below takes the finished ones away, and a crafter puts them into cartridges. Type `burn my 255` at once.

**The label:** an anvil changes the name of a cartridge.

## Sharing a game

| How | What others get |
|---|---|
| A cartridge | the game, ready to play |
| Floppy, [network](network.html), [BBS](modem.html) | the file `.NES`, to write themselves |
| [Ender archive](archive.html): `repo commit` | the file, for players of all worlds |

The {% include i.html id="uv_eraser" %} erases chips that nobody needs.

## Games of others

Share and sell only what is yours or what its author allows. The owner of a server can switch writing off: `cartridgeWriting` in the [settings](server.html).
