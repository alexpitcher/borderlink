# Editable asset sources

`blockbench/*.bbmodel` are the **source of truth** for BorderLink's equipment models: geometry, per-face UVs and the
embedded texture sheet. Open them in [Blockbench](https://www.blockbench.net/) (Java Block/Item format), edit, save.

| File | Runtime models cut from it (`assets/borderlink/models/block/`) | Texture |
|---|---|---|
| `gate.bbmodel` | `gate_door` (static housings), `gate_door_display` (item/GUI: housings + leaves), `gate_leaf_l`, `gate_leaf_r` (animated by the client renderer), `gate_indicator_open/closed/moving` (lit lenses) | `textures/block/gate.png` (256²) |
| `reader.bbmodel` | `gate_reader` | `textures/block/reader.png` (128²) |
| `kiosk.bbmodel` | `passport_kiosk` | `textures/block/kiosk.png` (128²) |
| `passport.bbmodel` | `passport` (booklet body, drawn by `PassportItemRenderer`; elements carry tint indices 0 cover / 1 foil / 2 ribbon) | `textures/block/passport.png` (128²) |
| `bms.bbmodel` | `bms` (Border Management System workstation) | `textures/block/bms.png` (128²) |
| `console.bbmodel` | `console_dl/dc/dr`, `console_wl/ch/wr`, `console_ml/mc/mr` (nine cells, operator looking north) | `textures/block/console.png` (512²) |
| `booth_desk.bbmodel` | `booth_desk` (staffed passport-control desk, steel and frosted glass, with a clear glazed passenger screen; the glass is its own translucent model `booth_desk_glass`, `booth_desk_item` is everything in one model for the item: counter, officer monitor/keyboard/ink pad/stamp, passenger tray, status lamp, nameplate; authored FACING=NORTH, passenger side north, officer side south) | `textures/block/booth_desk.png` (128²) |
| `booth_counter.bbmodel` | `booth_counter` (glazed counter section beside the desk: same cabinet, top and glazed screen with slot, pen holder, 'wait' plate), `booth_counter_glass` (its translucent panes), `booth_counter_item` (all in one, for the item) | `textures/block/booth_counter.png` (128², the desk's sheet plus the plate) |
| `booth_cubicle.bbmodel` | `booth_wall` (lower wall: frosted lit white glass in a steel frame), `booth_wall_glass` (upper wall: clear glass, translucent), `booth_canopy` (steel roof slab, y0..3 of the cell above the walls); walls are 3 px slabs flush to the north edge, authored FACING=NORTH | `textures/block/booth_cubicle.png` (128²) |

Element names are `group/part` (e.g. `housing_l/post`, `leaf_r/pane`, `head/glass`); each runtime model is a set of name
patterns listed under `borderlink.outputs` in the `.bbmodel`. Keep names stable: the exporter and renderer rely on them.

## Workflow

For the Border Operations Console, `python3 scripts/author/console.py` writes its original model, blockstate and
geometry reference. Run `python3 scripts/design/console_mockups.py` then `python3 scripts/design/console_recipe.py`
to refresh the **fictional design art only**. Render with
`python3 scripts/preview/preview.py scripts/preview/recipes/console.json --views front,rear,side,operator,incident`.
Keep `ConsoleLayout` in step with `assets-src/console-concepts/console_geometry.json`. See the
[operator guide](../docs/guides/operations-console.md) for provenance and live controls.

**Look before you build.** After every edit, render a preview and show it to the owner before anything below: `python3 scripts/preview/preview.py --bb assets-src/blockbench/<name>.bbmodel --output <model>` (about half a second, no Java; see [`docs/guides/design-preview.md`](../docs/guides/design-preview.md)). Export, build and test only once the design is accepted.

```
# edit assets-src/blockbench/<name>.bbmodel in Blockbench, save, then:
python3 scripts/export_assets.py            # writes models + textures (stdlib only, deterministic, byte-exact)
python3 scripts/export_assets.py --check    # what CI runs: fails if the runtime files differ from the sources
./gradlew test                              # AssetValidationTest: references, UV bounds, texture sizes, renderer contracts
./gradlew runClient -Pscreenshots           # real-client screenshots into run/screenshots (see docs/guides/testing.md)
```

Contracts you must keep when editing (checked by `AssetValidationTest`): the reader's `head/glass` element, its tilt and
pivot (`client/ReaderGeometry.java`); the leaf hinge at x=1 / x=15, z=8 (`render/RenderGateDoor.java`); door housings
within x0–2 / x14–16, z2.5–15 (`block/BlockGateDoor.java` collision). Changing those means changing the Java too.

## Z-fighting (flicker) guard

Two cuboids with a face on, or within 0.05 px of, the same plane facing the same way are drawn at the same depth, so the GPU alternates
between them as the camera moves. `python3 scripts/fix_coplanar.py` pushes the smaller cuboid's face 0.05 px in front (invisible) and
`--check` is a pure check; `AssetValidationTest.noCoplanarSameDirectionFacesOverlap` fails on any overlap, including the gate indicator
lenses against the housing. After editing in Blockbench run the tool, then `export_assets.py`. A still screenshot cannot show this
defect; it shows as shimmer while moving.

## Authoring from code (`scripts/author_assets.py`)

The initial models and textures were written as code (`scripts/author/`, needs Pillow) so they are reviewable and
reproducible. Running `python3 scripts/author_assets.py` **overwrites** the `.bbmodel` files and `screen/icons.png`; it is
a bootstrap/regeneration tool, not part of CI, and anything edited by hand in Blockbench is lost if you run it.

## Not verified

The `.bbmodel` files follow the Blockbench 4.x Java-block schema as written by hand from its documented structure; they have
**not been opened in the Blockbench application** in this environment (no GUI/Blockbench available). The runtime export
derived from them is what was verified in game. If Blockbench rejects a file, that is a bug to fix in `scripts/author/model.py`.
