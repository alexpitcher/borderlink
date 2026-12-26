# Design preview: look at an asset before building and testing it

Gradle builds and real-client runs take minutes. Design iteration should take seconds. `scripts/preview/preview.py` renders any BorderLink
block or item model (or a straight `.bbmodel` source) to a PNG contact sheet in about half a second, with no Java, Minecraft or Gradle.

**Rule for in-game assets and items:** render a preview, show it to the owner, and iterate on it. Build, run GameTests and take real-client
screenshots only after the design is accepted.

## Use

```
pip3 install pillow numpy                                   # once

python3 scripts/preview/preview.py security_beacon                                  # a runtime model (models/block|item/<name>.json)
python3 scripts/preview/preview.py --bb assets-src/blockbench/security_beacon.bbmodel --output security_beacon   # from the editable source, nothing written
python3 scripts/preview/preview.py scripts/preview/recipes/security_light.json      # a recipe: scene parts, stand-ins and states
python3 scripts/preview/preview.py gate_reader --views iso_nw,front,top,gui --size 400 --out /tmp/reader.png
```

The sheet is written to `build/preview/<name>.png` (git-ignored) unless `--out` is given. Views: `front back left right top below iso_ne iso_nw
iso_se iso_sw iso_below gui` (`gui` approximates the inventory icon from the model's `display.gui`; the default set is six angles). `--dark`
dims the world so only emissive faces stay bright, which is how lights and screens read at night or under shaders. Every view carries a
one-block scale bar; `--frame` also draws the 1x1x1 block outline.

## The loop

1. Edit the design: `python3 scripts/author/<asset>.py` (or Blockbench).
2. `python3 scripts/preview/preview.py --bb assets-src/blockbench/<asset>.bbmodel --output <model>`: previews the source directly.
3. Show the PNG to the owner (in chat as an image attachment, or in the PR). Change it; go back to 1 until it is accepted.
4. Only then: `python3 scripts/export_assets.py`, `./gradlew test`, GameTests, and a real-client run (`docs/guides/testing.md`).

## Recipes (things a renderer draws at runtime)

Some parts are not in the model: a block-entity renderer draws the lit diffuser of the security light, the booth's screens and so on. A recipe
(`scripts/preview/recipes/*.json`) composes models and adds stand-in elements so the preview shows the finished look:

```json
{"name": "security_light",
 "parts": [{"model": "block/security_ceiling_light", "at": [0, 0, 0], "ry": 0}],
 "extras": [{"context": true, "from": [-24, 16, -24], "to": [40, 18, 40], "faces": {"down": {"color": [205, 200, 192]}}}],
 "states": {"idle": {"extras": [{"from": [2.5, 14.5, 5.5], "to": [13.5, 14.51, 10.5], "faces": {"down": {"color": [226, 230, 234]}}, "emissive": true}]},
            "alarm bright": {"dark": true, "extras": [...]}},
 "views": ["below", "iso_below", "right", "gui"]}
```

`parts` place models (block units, `ry` turns about the block centre), `extras` are plain coloured boxes (`emissive: true` stays full
bright, `context: true` is scenery that is ignored when framing), `states` render one row each.

## Examples

| Recipe: security light, idle and alarm in a dark room | Straight from the `.bbmodel` source |
|---|---|
| ![security light](../evidence/design-preview/security_light_recipe.png) | ![security beacon](../evidence/design-preview/security_beacon_from_bbmodel.png) |

The light's diffuser is not in the model (a block-entity renderer draws it), so `scripts/preview/recipes/security_light.json` supplies it as an
emissive stand-in. Copy that recipe as the starting point for a new one.

## Generated previews

`scripts/preview/large_station_board.py` builds a housing recipe whose screen carries a real large-board layout (painted by
`scripts/pids/preview_large.py`). Its previews are in `docs/evidence/design-preview/large-station-board/`. A recipe may have no `parts`: a housing
made only of `extras` works.

## Adding a recipe

1. Copy `scripts/preview/recipes/security_light.json` to `scripts/preview/recipes/<asset>.json`.
2. List the models under `parts`. Positions (`at`) are in 1/16 block units, `ry` turns a part about the block centre (0/90/180/270).
3. For everything a renderer or the world adds at runtime, add `extras` with the same geometry the renderer uses (take the numbers from the
   renderer class, e.g. `RenderSecurityLight`). Each extra is a vanilla-style element (`from`, `to`, `faces`); a face takes `{"color": [r, g, b]}`
   instead of a texture. Keep the stand-in in step with the renderer, or the preview lies.
4. Give each look a state (`idle`, `alarm bright` ...); set `"dark": true` for states that are meant to be judged in a dim room.
5. Run it and look at it before showing it: a wrong stand-in position is obvious in the `below` and `iso_*` views.

## How it works (for changing the tool)

- Models are loaded as the game does: `parent` chains are merged (child textures, display and elements win); `item/generated` becomes a
  one-pixel slab; `builtin/entity` models cannot be previewed (the tool says so and asks for a recipe stand-in). A `.bbmodel` is turned into
  a runtime model in memory by `scripts/export_assets.py`'s own `export_model`, with its embedded texture sheet, so the preview and the
  export can never disagree.
- Each face is a parallelogram (origin plus a `u` and a `v` vector, seen from outside). The UV tables follow vanilla: north `u = -x`, south `u = +x`,
  east `u = -z`, west `u = +z`, up `v = +z`, down `v = -z`, `v` running down the image for the side faces; face `rotation` 0/90/180/270 is applied
  to the texture. Element rotation turns the corners about the element origin; faces turned away from the camera are culled as in vanilla.
- Rasterising is orthographic with a z-buffer in numpy: for each face the pixels in its bounding box are inverse-mapped to `(a, b)` in `[0, 1]^2`
  and sampled from the texture with nearest-neighbour. Opaque faces first, then translucent faces blended without writing depth. Views are
  rendered at 2x and box-filtered down.
- Shading: up 1.0, north/south 0.8, east/west 0.6, down 0.5 (vanilla), `shade: false` is 1.0, emissive faces ignore shading and `--dark`.
- Tint indices (`tintindex`) are not applied: tinted faces (passport cover, foil, ribbon) show the plain texture.

## Troubleshooting

- `No module named numpy` or `PIL`: `pip3 install pillow numpy`.
- Missing texture shows magenta and black: the model refers to a texture that is not in `textures/` (or `--bb` was given a model whose texture is not the embedded sheet).
- A face is missing: it is probably culled (seen from behind) or the model has no face there (ceiling and wall mounted items omit the faces against the mount).
- The agent image viewer can lag behind a freshly written file; write to a new filename or retry once.
- Mirrored or rotated text on a face: compare with the UV rules above, then with a real client before trusting the tool for that case.

## What it is and is not

Orthographic, nearest-neighbour textures, vanilla face shading, element rotation, emissive faces (Forge `forge_data`), translucent models,
`parent` chains and flat `item/generated` sprites. It is a design aid: it does **not** show world lighting, shaders, animation, block-entity
renderer output (except through recipe stand-ins), GUI screens or what the block looks like against a real build. Say so when showing a
preview, and still verify in a real client afterwards. The `gui` angle is an approximation; compare it with a real inventory icon once.
