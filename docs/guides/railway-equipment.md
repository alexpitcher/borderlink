# Railway equipment (optional MTR objects)

`resourcepacks/borderlink-railway/` adds British railway equipment that the modpack's railway mods do not have, as MTR 4.0.5 **Decoration Objects**. Every block in the pinned MTR, JCM, London Underground, BTA, MSD, France, Tianjin, Renfe, Russian Metro, UMD and Metro Deco mods was audited first (#85, [coverage record](../evidence/british-coverage-85/README.md)). They have no surface overhead line equipment (MTR has tunnel wires only), no platform sector markers, and no British platform canopy, platform bench or help point (only Hong Kong help lines and generic benches). No Java, no BorderLink dependency.

| Object | What it is |
|---|---|
| `borderlink_ohle_mast` | Steel mast on a concrete base, 7 blocks high, with a cantilever (top tube, stay, insulators, registration arm) reaching 3 blocks to the track centre. |
| `borderlink_ohle_span_16`, `borderlink_ohle_span_8` | Contact wire 5 blocks above rail level and messenger wire, with droppers every 2 blocks, centred on their block. |
| `borderlink_sector_a` … `_f` | Double-sided platform sector signs that hang from the block above. |
| `borderlink_platform_canopy` | A 4-block section of a British platform canopy: green cast columns at the back, a roof falling towards the platform edge, and a cream fretted valance of pointed boards along the edge (2.3 blocks clear above the platform). |
| `borderlink_platform_bench` | A two-seat platform bench, perforated steel seat and back on a steel frame with armrests. |
| `borderlink_help_point` | A station help point column with information and emergency buttons; the face reads from front and back. |

## Placing them

1. Enable `borderlink-railway` in Options → Resource Packs above MTR's (the BorderLink modpack carries it, off by default). Place MTR's **Decoration Object** and choose the object in its selector.
2. **Mast:** stand beside the track, look along it with the track on your **right**, and place the mast 3 blocks from the track centre. The cantilever reaches to your right. Put a mast every 16 blocks (or every 8 with the short span).
3. **Wire:** place a span on the track centre line, facing along the track, half-way between two masts: a 16-block span between masts 16 blocks apart, an 8-block span between masts 8 blocks apart. Use the same base level as the masts.
4. **Sector signs:** place under a canopy or ceiling; the sign hangs from the block above and reads from both sides.
5. **Canopy:** stand on the platform, look along it with the track on your **right**, and place sections every 4 blocks along one line, two blocks back from the platform edge block (one platform block between them). The valance then lands just inside the edge.
6. **Bench:** look along the platform with the track on your **left**; the seat faces the track. It is 1.8 blocks long, so leave a block between it and a canopy column.
7. **Help point:** face the track or away from it when placing; the face is printed on both of those sides.

MTR rotation and offset fields in the Decoration Object screen adjust any of them (for example 180° for a mast on the other side).

## Design and source

`python3 scripts/railway_objects/build_pack.py` generates everything (boxes in block units, per-object 128x128 texture, Barlow lettering); `--check` regenerates in a temporary folder and compares; `--preview` renders `build/preview/railway-*.png` offline. Each OBJ uses `g`/`usemtl default.png` and V=1 at the top with `flipTextureV`, the format verified for the national totems.

| Preview (offline) | |
|---|---|
| ![ohle](../evidence/railway/preview_ohle.png) | ![sectors](../evidence/railway/preview_sectors.png) |
| ![platform](../evidence/british-coverage-85/preview_platform.png) | ![bench and help point](../evidence/british-coverage-85/preview_close.png) |

## Verified on the Core jump box (14 December 2026)

Minecraft 1.20.1, Forge 47.4.28, MTR 4.0.5, Mesa llvmpipe, fresh flat world. A fixture placed three masts 16 blocks apart beside a gravel track line, two 16-block spans and one 8-block span on the centre line, and A-F under a slab canopy. All objects resolved on the client; masts, cantilevers and wires line up, the contact wire sits well above a player, and the sector signs read from both sides. A span stays drawn with its own block behind the camera.

| Overview | Along the track | Side |
|---|---|---|
| ![overview](../evidence/railway/core_mtr405_overview.png) | ![along](../evidence/railway/core_mtr405_along_track.png) | ![side](../evidence/railway/core_mtr405_side.png) |

![sector signs from behind](../evidence/railway/core_mtr405_sectors_back.png)

The first run placed masts on the wrong side: MTR turns the object to the placing player's facing, with the model's +x on the player's right, hence the placement rule above.

Not checked: a real MTR track and train under the wire (pantograph clearance), curves (spans are straight), shaders, long-distance culling beyond a few blocks.

## Platform canopy, bench and help point, verified on Core (15 December 2026)

Same setup, with `./gradlew runClient -Prailway` (`src/gametest/.../dev/RailwayShowcase.java`). It builds a platform with MTR's UK edge beside a real MTR track, five canopy sections, two benches and a help point, and logs MTR's lookup of each object. All three resolved (`Loaded 13 objects`). Screenshots and the log are in the [coverage record](../evidence/british-coverage-85/README.md).

![along the platform](../evidence/british-coverage-85/core_along_platform.png)

Not checked: a train under the canopy (vehicle clearance).
