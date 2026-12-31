---
description: "A cartridge with the game of a player, or with a file of the owner of the server."
guides: [gamedev, console]
with: [console_8bit, eprom_written, cartridge_blank]
---
## The game of a player

Craft a {% include i.html id="eprom_written" text="chip with a game" %} with an {% include i.html id="cartridge_blank" text="empty cartridge" %}. An anvil changes the name. Craft the cartridge alone and you get the chip and the empty cartridge back.

## A file of the owner of the server

Only the owner of the server can make one:

1. Set `cartridgeFiles = true` in the server settings of the mod.
2. Put the `.nes` file into the folder `config/tactcraft/cartridges`.
3. Enter `/tactcraft cartridge name.nes`.

- The owner is responsible for the rights. Every player who sees the game gets the file.
- It understands the chips NROM, MMC1, UxROM, CNROM, MMC3 and AxROM. If there is another one in the file, the console says so.
