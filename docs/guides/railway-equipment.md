# Railway equipment (optional MTR objects)

`resourcepacks/borderlink-railway/` adds two things the modpack's railway mods do not have, as MTR 4.0.5 **Decoration Objects**. The pinned MTR, JCM, London Underground, France, Tianjin, Renfe, Russian Metro and Metro Deco mods were audited first (#85): benches, clocks, buffer stops, help points, ticket barriers, speed boards and lights already exist, while surface overhead line equipment (MTR has tunnel wires only) and platform sector markers do not. No Java, no BorderLink dependency.

| Object | What it is |
|---|---|
| `borderlink_ohle_mast` | Steel mast on a concrete base, 7 blocks high, with a cantilever (top tube, stay, insulators, registration arm) reaching 3 blocks to the track centre. |
| `borderlink_ohle_span_16`, `borderlink_ohle_span_8` | Contact wire 5 blocks above rail level and messenger wire, with droppers every 2 blocks, centred on their block. |
| `borderlink_sector_a` … `_f` | Double-sided platform sector signs that hang from the block above. |

## Placing them

1. Enable `borderlink-railway` in Options → Resource Packs above MTR's (the BorderLink modpack carries it and enables it by default). Place MTR's **Decoration Object** and choose the object in its selector.
2. **Mast:** stand beside the track, look along it with the track on your **right**, and place the mast 3 blocks from the track centre. The cantilever reaches to your right. Put a mast every 16 blocks (or every 8 with the short span).
3. **Wire:** place a span on the track centre line, facing along the track, half-way between two masts: a 16-block span between masts 16 blocks apart, an 8-block span between masts 8 blocks apart. Use the same base level as the masts.
4. **Sector signs:** place under a canopy or ceiling; the sign hangs from the block above and reads from both sides.

MTR rotation and offset fields in the Decoration Object screen adjust any of them (for example 180° for a mast on the other side).

## Design and source

`python3 scripts/railway_objects/build_pack.py` generates everything (boxes in block units, per-object 128x128 texture, Barlow lettering); `--check` regenerates in a temporary folder and compares; `--preview` renders `build/preview/railway-*.png` offline. Each OBJ uses `g`/`usemtl default.png` and V=1 at the top with `flipTextureV`, the format verified for the national totems.

| Preview (offline) | |
|---|---|
| ![ohle](../evidence/railway/preview_ohle.png) | ![sectors](../evidence/railway/preview_sectors.png) |

## Verified on the Core jump box (14 December 2026)

Minecraft 1.20.1, Forge 47.4.28, MTR 4.0.5, Mesa llvmpipe, fresh flat world. A fixture placed three masts 16 blocks apart beside a gravel track line, two 16-block spans and one 8-block span on the centre line, and A-F under a slab canopy. All objects resolved on the client; masts, cantilevers and wires line up, the contact wire sits well above a player, and the sector signs read from both sides. A span stays drawn with its own block behind the camera.

| Overview | Along the track | Side |
|---|---|---|
| ![overview](../evidence/railway/core_mtr405_overview.png) | ![along](../evidence/railway/core_mtr405_along_track.png) | ![side](../evidence/railway/core_mtr405_side.png) |

![sector signs from behind](../evidence/railway/core_mtr405_sectors_back.png)

The first run placed masts on the wrong side: MTR turns the object to the placing player's facing, with the model's +x on the player's right, hence the placement rule above.

Not checked: a real MTR track and train under the wire (pantograph clearance), curves (spans are straight), shaders, long-distance culling beyond a few blocks.
