---
description: "A cartridge with a file that the owner of the server has added."
guides: [console]
with: [console_8bit]
---
Only the owner of the server can make one:

1. Set `cartridgeFiles = true` in the server settings of the mod.
2. Put the `.nes` file into the folder `config/tactcraft/cartridges`.
3. Enter `/tactcraft cartridge name.nes`.

- The owner is responsible for the rights. Every player who sees the game gets the file.
- It understands the chips NROM, MMC1, UxROM, CNROM, MMC3 and AxROM. If there is another one in the file, the console says so.
