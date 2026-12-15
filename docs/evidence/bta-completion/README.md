# British Transport Addon completion (#152): evidence

What it does: every British Transport Addon (BTA, mod id `jta`) block draws, and every block BTA ships a blockstate for exists in game.
See `modpack/README.md`, "British Transport Addon: every block", for how.

## Audit in a real client (Core, 15 Dec 2026)

Forge 1.20.1-47.4.28 client (`runClient`, gametest fixture), BTA 1.0.0-beta.3 (SHA-1 `c27311784dd55ef1fa92b3e30020a5e627213f70`),
the official BTA 1.0.0-alpha.7-h3 file in `borderlink/bta-legacy/` (SHA-1 `99b5d94442bd35520c72005bae55515daff4c198`), MTR 4.0.5,
London Underground Addon 2.2.4. For every `jta` block state whose render shape is MODEL, the fixture asks the game for its baked
model and fails it if it is the missing model, or if any quad uses the missing texture; the same for every `jta` item.

| | blocks | states | broken states | items | broken items |
|---|---|---|---|---|---|
| BTA on its own (before, earlier run of the same audit) | 196 | 7,181 | 2,052 | 200 | 97 |
| registered by BorderLink (BTA ships the blockstate, never registers it) | 1,383 | 19,828 | **0** | 1,383 | **0** |
| registered by BTA itself, with BorderLink's fixes | 196 | 6,761 * | **0** | 200 | **0** |

\* states drawn by a block-entity renderer (render shape not MODEL, for example BTA's barrier platforms) are left out of the count.

Before this change those 1,383 blocks did not exist in game at all, and 82 of BTA's own 196 blocks had broken states.

## What was wrong in BTA, and what BorderLink does about it

- 1,383 blockstates the code never registers: registered by BorderLink under BTA's own ids (BTA's own registration wins if a later release has it).
- Models and textures beta.3 dropped: served from the official alpha.7-h3 jar (the last release that had them), never copied into BorderLink.
- 1,776 element rotations with only an angle (no axis or origin): Minecraft refuses the whole model. Completed to a y turn about the block centre.
- Faces left on `#missing`, unset texture variables (`#color` on base bollards), textures outside the block atlas, textures under another folder or with `-` for `_`: corrected.
- Angled models that never turned (the roadwork barriers' `_22_5` / `_45` / `_67_5` only re-point at the straight model): turned with Forge's model root transform, which turns tilted parts too.
- Blockstates that leave states without a model (ticket barriers' `pending` and `open_concessionary`), name a property the block lacks (`british_rail_platform_alt`), or are missing (platform signs, level-crossing barrier): completed against the block's real properties (`scripts/bta_completion/bta_registered_states.json`, dumped from the client).
- A blockstate naming `british_raiL_tri` (capital L): no pack can override it, so BorderLink binds that block's states to turned models while baking.
- About 30 files that exist in no BTA release: BorderLink's own art (`own_art_preview.png`; `scripts/bta_completion/own_art.py`).
- Blocks BorderLink registers get a cutout render layer, as BTA's code gives its own (transparent sign corners drew black without it).

## Screenshots (client, Core)

- `bta_complete_signs_row.png`: road and rail signs on posts, all registered by BorderLink.
- `bta_complete_angles.png`: one sign family at 0, 22.5, 45 and 67.5 degrees next to BTA's own hand-turned family.
- `bta_complete_roadwork_barriers.png`: roadwork barriers at the four angles (they did not turn before).
- `bta_complete_furniture.png`: shelters, double bollard, brick window wall, forecourt.
- `own_art_preview.png`: BorderLink's original pieces, rendered with `scripts/preview` before the build (jta textures are solid stand-ins there).

## Tests

- `./gradlew test --tests '*BtaRecipeTest'`: offline, against the two pinned jars (fetched by the generator): every blockstate's models and
  every face texture resolve inside the block atlas, every rotation is complete, every state of every block has a model, turns follow
  BTA's own angled signs, roadwork barriers turn. 4 tests, 0 failures.
- `python3 scripts/bta_completion/build_recipe.py --check` and `python3 scripts/bta_completion/own_art.py --check`: the committed recipe
  and art match the pinned jars.

Not checked: a dedicated server with the client joining (the blocks are registered on both sides from the same recipe; the art is
client only); every block placed and looked at by a person (the audit covers every state's baked model instead).
