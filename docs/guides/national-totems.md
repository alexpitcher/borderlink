# National entrance totems (optional MTR objects)

`resourcepacks/borderlink-totems/` adds 18 decorative MTR 4.0.5 objects: welcome and border control for France, the UK, Germany, Austria, Belgium, Ireland, Luxembourg, Russia and the historical Soviet Union (SUN). No BorderLink installation is needed. Placing a sign does not create a crossing.

- Shared master model `models/totem.obj`: 1 x 3 blocks, 0.125 block thick, centred, standing on y=0 (units: blocks). Texture 128 x 384 per totem.
- Palettes follow the overhead signs (FR #14263C, GB #131313, DE #19334F, AT #202A36, BE #192638, IE #102C29, LU #102A40), the Soviet totems use a dark crimson panel (#5A1519) with a gold keyline (#E6B83A) and the game's own Soviet flag, whose emblem mask is read from `Flag.java` so there is one copy; keyline frame, dark plinth band, flag, local-language heading, footer in the second language; border variants carry a passport pictogram.
- The editable source draws the flags and passport symbol directly. Text uses the repository's [Barlow SemiBold](../../assets-src/fonts/README.md). Secondary greetings occupy two lines; the generator rejects text that would need to shrink below 16 px.
- The OBJ uses V=1 at the top. The MTR object entries request `flipTextureV` to convert to image coordinates. Both broad faces read left to right.
- The OBJ declares `g totem` and `usemtl default.png`. MTR 4.0.5 drops faces without a material group, and only the material name `default.png` maps to the object's `textureResource`. An empty or `_` name renders plain white.

## Preview and package

From the repository root with Pillow 11.3.0 (and NumPy for preview only):

```sh
python3 scripts/totems/preview_totems.py
# After reviewing build/preview/totems-{welcome,border}.png:
python3 scripts/totems/build_pack.py
python3 scripts/totems/build_pack.py --check
python3 scripts/packs/build_zips.py   # build/resourcepacks/borderlink-totems-<version>.zip with the other optional packs
```

The preview uses `scripts/preview/preview.py` to draw the source OBJ quads, not Minecraft lighting or the MTR renderer. `--check` regenerates in a temporary directory and checks the file list, metadata, geometry and image pixels. `scripts/packs/build_zips.py` packages it reproducibly with BorderLink's other optional packs; the Prism import carries it, on by default.

## Placement check

1. In a disposable Core jump-box instance (Forge 1.20.1, MTR 4.0.5), put `build/resourcepacks/borderlink-totems-<version>.zip` in `resourcepacks/` and enable it. Leave three clear blocks above a solid floor.
2. Place MTR's **Decoration Object**, open its object selector and choose **France welcome totem**. Place **France border totem** beside it. Use default transforms.
3. At player height, check that both stand on the floor, reach three blocks high, show the flag above the lettering and read correctly from both sides. Check the thin edges from an angle. Remove the objects before disabling the pack.

## Verified on the Core jump box (14 December 2026)

Minecraft 1.20.1, Forge 47.4.28, MTR 4.0.5, Java 17, Mesa llvmpipe, fresh flat world, `borderlink-totems-0.1.0.zip` enabled. A dev-only fixture placed MTR's Decoration Object (`mtrsteamloco:eye_candy`) three times with default transforms: MTR's own teapot as a control, **France welcome** and **France border**. The client resolved all three object IDs. Both totems stand on the floor at three blocks high, textured, with the flag above the lettering. Both broad faces read correctly. Thin edges are visible at an angle.

| Front | Back | Angle |
|---|---|---|
| ![front](../evidence/totems/core_mtr405_front.png) | ![back](../evidence/totems/core_mtr405_back.png) | ![angle](../evidence/totems/core_mtr405_angle.png) |

The first two Core runs found the two OBJ defects described above (no faces, then plain white faces). Not checked: the other twelve objects individually (same model and generator), shaders, the object selector screen and native-speaker review of the text.

## Russia (#106, Core jump box, 14 December 2026)

`borderlink_totem_ru_welcome` and `borderlink_totem_ru_border`. Barlow has no Cyrillic, so the Russia lettering uses PT Sans Bold (SIL OFL 1.1,
ParaType; provenance in `assets-src/fonts/README.md`), at build time only. «Добро пожаловать в Россию» takes three lines rather than shrinking
below the generator's 16 px floor; when a first line must shrink, the second line follows it to the same size. The other fourteen totems are
byte-identical to before. Placed in MTR 4.0.5 beside Luxembourg's, both resolve, stand on the floor and read from front and back.

| Front | Back |
|---|---|
| ![front](../evidence/totems/core_mtr405_russia_front.png) | ![back](../evidence/totems/core_mtr405_russia_back.png) |
