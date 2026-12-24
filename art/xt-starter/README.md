# TactCraft — XT starter assets

Five requested asset families from ASSETS.md stage 3: pc_case_xt, monitor_mono, keyboard_xt, floppy_360k_blank, floppy_360k_freedos. Four switch/disk case variants. Three block families have editable Java Block/Item `.bbmodel` and Minecraft JSON exports. All PNG game textures are 16×16 RGBA. Front faces north. No third-party logos.

- Copy `assets/tactcraft/` into the mod resource root when it exists.
- `blockbench/` has embedded PNG textures for each editable model.
- Screen plane: north face, x=3..13, y=5..12.5, z=0.35 (4:3); overlay actual guest display here, offset toward north slightly to avoid z-fighting.
- Case variants: `pc_case_xt`, `_on`, `_disk`, `_on_disk`. Integrator maps them to actual blockstate properties; no blockstates provided yet because block code/property names are not defined.
- Item model data in Minecraft 1.21.1 resource layout. No audio or other stages.
- Preview is of the actual geometry and sprites. JSON schemas and texture paths checked; no in-game or Blockbench import test yet.
