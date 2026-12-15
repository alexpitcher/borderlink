# Railway construction templates

`schematics/railway/` is a small library of reusable railway building blocks for the BorderLink modpack's Create and WorldEdit (#86). It contains two side-platform and island-platform segments, a tunnel, a viaduct, an embankment, a cutting and a platform shelter. Every template is supplied in two formats:

- `.nbt` (vanilla structure) for **Create's Schematicannon** and structure blocks;
- `.schem` (Sponge v2) for **WorldEdit**, which does not read structure files.

They contain physical blocks only. MTR rails, rail-based platforms and signals are MTR's logical data, so lay them afterwards with MTR's tools.

![All templates, offline preview](../evidence/railway-templates/preview.png)

## Templates

Track templates run along **+z (south)** and are 16 blocks long, so segments tile end to end. The origin is the **north-west bottom corner**: the lowest, most negative x and z.

| File | Size (x×y×z) | Track centre columns | Rail level | What it is |
|---|---|---|---|---|
| `platform_side_16` | 7×2×16 | x = 1 | y = 1 | Single track with a 4-wide platform to the east. Edge: MTR platform blocks at x = 3. |
| `platform_island_16` | 11×2×16 | x = 1, 9 | y = 1 | Two tracks either side of a 5-wide island. Edges at x = 3 and x = 7. |
| `tunnel_double_16` | 12×8×16 | x = 3, 8 | y = 1 | Double-track tunnel, 10 wide inside, 6 clear above rail level, lit every 8 blocks. |
| `cutting_double_16` | 12×7×16 | x = 3, 8 | y = 1 | Double-track cutting between 5-high retaining walls with a slab coping. |
| `viaduct_single_16` | 7×11×16 | x = 3 | y = 10 | Single-track viaduct: deck 8 above the ground, parapets, central pier at z = 6..9. |
| `embankment_single_16` | 11×5×16 | x = 5 | y = 5 | Single track on a 4-high embankment with 1:1 grassed sides. |
| `viaduct_arch_16` | 7×13×16 | x = 3 | y = 12 | Single-track brick arch viaduct: one 12-block semicircular span with 2-block piers (segments end to end make a continuous viaduct), deck 10 above the ground, parapets. |
| `bridge_truss_16` | 9×9×16 | x = 4 | y = 2 | Single-track through-truss bridge: two Warren trusses 8 apart with iron-bar diagonals, end portals, 5 clear above the rail. Place it between abutments or piers. |
| `platform_shelter` | 3×4×6 | none | n/a | Waiting shelter: open to the west, glass back and ends, bench, slab roof. |

Layout rules:

- **Rail level** is the layer where you place MTR rail nodes on the marked columns. It is directly above the gravel bed.
- **Platform blocks** are MTR `platform` blocks, flush with the rail level. They are one empty column away from the rail centre, so a three-wide train's side is flush with the platform edge.
- **Clearance:** a train up to three blocks wide keeps at least one block from every tunnel wall, cutting wall and viaduct parapet.
- **Double track** is at five-block centres in the tunnel and cutting. Around the island it is eight blocks apart.
- **Shelter placement:** stand the shelter on a platform deck, one block above rail level. On `platform_side_16`, place its origin at x = 4 and y = 2 of the platform segment. It then sits behind the edge column, so the yellow line stays clear.

Palette: gravel, smooth stone, smooth-stone slab, polished andesite, stone bricks, stone-brick wall, sea lantern, dirt, grass, glass, dark-oak log, dark-oak slab, dark-oak stairs and `mtr:platform`.

`mtr:platform` is the only non-vanilla block, and it appears only in the platform templates. Without MTR, those positions load as air.

## Using them

**Create Schematicannon** (Create 6.0.8 in the modpack)
1. Copy the `.nbt` into the game folder's `schematics/`.
2. At a **Schematic Table**, write it onto an **Empty Schematic**.
3. Use the schematic to position it. The origin is the north-west bottom corner, and Create's own rotate and mirror tools work.
4. Load it into a **Schematicannon** with gunpowder and the blocks. A Creative Crate supplies blocks in creative.

**WorldEdit** (7.2.15)
1. Copy the `.schem` into `config/worldedit/schematics/`.
2. Run `//schem load <name>`, then `//paste -a`. The origin is the template's north-west bottom corner and goes where you stand.
3. Use `//rotate 90` before pasting to turn a segment east–west.

**Structure block**
1. Copy the `.nbt` to `<world>/generated/minecraft/structures/<name>.nbt`.
2. Load `minecraft:<name>` in a structure block set to Load mode.

**Then lay the railway**
1. Place MTR rail nodes on the marked columns at rail level and connect them with a rail connector.
2. Use a platform rail connector along platform edges so MTR creates the platform.
3. Add signals and stations as usual.

## Bridge templates (design preview)

![arch viaduct and through-truss, end, side and isometric](../evidence/railway-templates/bridges_preview.png)

`index.json` in `schematics/railway/` lists every template's size, rail columns and rail level (generated with them, checked in CI).

## Source

`python3 scripts/railway_templates/build.py` generates both formats of every template.

- The generator uses only the standard library. It includes a small NBT writer, writes gzip with a fixed timestamp, and uses DataVersion 3465 (Minecraft 1.20.1).
- `--check` regenerates both formats and `index.json` in memory and compares them byte for byte. CI runs it. The generator also refuses a template that has any block in the three-wide, four-high clearance of its rail column.
- `--preview` renders `build/preview/railway-templates.png` with the repository preview renderer. It needs Pillow and NumPy.

The geometry is original.

Why it is built this way:

- **Code-generated geometry:** blocky geometry is easier to review as code than as hand-built world saves. Dimensions, clearances and rail columns stay exact and documented.
- **Two formats:** shipping only `.nbt` would have left WorldEdit users without a loader, because WorldEdit 7 reads only `.schem` and `.schematic`.
- **Bridges are original generic designs** (a Victorian-style brick arch viaduct and a Warren through-truss), not copies or recreations of any real bridge. No licensed source for real bridge schematics was identified; if one is wanted, name the bridge and its licence and it can be adapted to the loading gauge here.

## Verified on the Core jump box (14 December 2026)

Test environment: Minecraft 1.20.1, Forge 47.4.28, MTR 4.0.5, Create 6.0.8 (SHA-1 matches the modpack pin) and WorldEdit 7.2.15, with Mesa llvmpipe in a fresh flat world.

A disposable fixture placed every template in three ways and compared the world with each template, block type by block type:

| Path | Result |
|---|---|
| Vanilla `StructureTemplate.placeInWorld` | All 7 templates matched: 176/176, 256/256, 578/578, 352/352, 592/592, 384/384 and 52/52 blocks. The island also matched at 256/256 after a 90° rotation. |
| WorldEdit 7.2.15 | Each `.schem` was read as `SPONGE_SCHEMATIC` and pasted. All 7 templates matched every block. |
| Create 6.0.8 | `SchematicItem.loadSchematic` read the island and shelter. A real **Schematicannon** with a Creative Crate printed both to `finished`, with 256/256 and 52/52 blocks matching. That includes the MTR platform blocks. |

MTR recalculates the platform `side` state when neighbouring blocks change, which is expected. The comparison checks block types.

| Platforms and shelter | Tunnel mouth | Embankment and cutting |
|---|---|---|
| ![platforms](../evidence/railway-templates/core_platforms.png) | ![tunnel](../evidence/railway-templates/core_tunnel_mouth.png) | ![embankment and cutting](../evidence/railway-templates/core_embankment_cutting.png) |

| Viaduct | Shelter from the track | Island rotated 90° |
|---|---|---|
| ![viaduct](../evidence/railway-templates/core_viaduct.png) | ![shelter](../evidence/railway-templates/core_shelter.png) | ![rotated](../evidence/railway-templates/core_island_rotated.png) |

| WorldEdit pastes | Schematicannon prints |
|---|---|
| ![worldedit](../evidence/railway-templates/core_worldedit_row.png) | ![schematicannon](../evidence/railway-templates/core_schematicannon.png) |

Not checked:
- the hand-driven Create GUI flow (Schematic Table upload and in-hand deploy); the fixture created the deployed item directly;
- the WorldEdit chat commands; the fixture used the same API those commands call;
- MTR rails and trains on the templates, including train clearance in motion;
- a dedicated server.

## Automated placement test (15 December 2026)

`RailwayTemplateGameTests` (in the GameTest suite, so in CI) places every template listed in `index.json` with `StructureTemplate.placeInWorld`, the way a structure block or Schematicannon does, on a real server: every block must match the template, the space above each rail column (three wide, four high) must be empty, and the truss's iron bars must join up after placement. It passed on the Core jump box with the other 258 GameTests. The two bridge templates were **not** placed with WorldEdit or a Schematicannon, and not looked at in a client: their `.schem` and `.nbt` come from the same writer that was checked for the first seven.
