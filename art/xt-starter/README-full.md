# TactCraft complete visual expansion

126 new artwork families (all remaining entries in ASSETS.md at the time of this package). 124 editable Java Block/Item .bbmodel models with matching Minecraft JSON exports, including state variants; monitor_color_on_case.json is an additional runtime-derived JSON, offset by -10.65 units to match MonitorBlock.DROP. Existing seven starter families remain in the art branch, giving 133 in total.

- Native RGBA 16×16 block/item/particle textures. All primary cube models within 0..16, front facing north.
- `assets/tactcraft` is the resource directory layout, copy into the actual mod resources directory. Existing placeholder XT component icons can be replaced at exactly the same filenames. Runtime registration, model state mapping and GUI blits are separate code work.
- Color CRT screen overlay = x 3..13, y 5..12.5, z=0.35. Derived on-case JSON matches the existing renderer's -10.65 offset.
- Portable radio and phone families include an inventory sprite and an in-hand cuboid model; `models/item/<name>_icon.json` is the sprite-only model for code to select. Their on/off/tx/open variants use explicit suffixes.
- Cable base/straight/center/connector/arm models look north-south; rotate the arm with blockstate code. Fan frame and blades are separate models.
- GUI case atlas is 256×256, content 176×214, slot positions match CaseMenu in the current branch; monitor frame transparent 224×168 opening x=16,y=36; radio knobs are separate transparent GUI PNGs; screen contents and widgets remain code-driven.
- Logo 512×512 and tab sprite 16×16; original brand-free artwork.
- Preview files show actual cube geometry and sprite pixels. All paths, model coordinates, embedded textures, and references checked; no in-game or Blockbench import test. Sound files intentionally not generated.
