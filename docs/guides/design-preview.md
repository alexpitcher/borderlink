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

## What it is and is not

Orthographic, nearest-neighbour textures, vanilla face shading, element rotation, emissive faces (Forge `forge_data`), translucent models,
`parent` chains and flat `item/generated` sprites. It is a design aid: it does **not** show world lighting, shaders, animation, block-entity
renderer output (except through recipe stand-ins), GUI screens or what the block looks like against a real build. Say so when showing a
preview, and still verify in a real client afterwards. The `gui` angle is an approximation; compare it with a real inventory icon once.
