# National entrance totems (optional MTR objects)

`resourcepacks/borderlink-totems/` adds 14 decorative MTR 4.0.5 objects: welcome and border control for France, the UK, Germany, Austria, Belgium, Ireland and Luxembourg. No BorderLink installation is needed. Placing a sign does not create a crossing.

- Shared master model `models/totem.obj`: 1 x 3 blocks, 0.125 block thick, centred, standing on y=0 (units: blocks). Texture 128 x 384 per totem.
- Palettes follow the overhead signs (FR #14263C, GB #131313, DE #19334F, AT #202A36, BE #192638, IE #102C29, LU #102A40), keyline frame, dark plinth band, flag, local-language heading, footer in the second language; border variants carry a passport pictogram.
- The editable source draws the flags and passport symbol directly. Text uses the repository's [Barlow SemiBold](../../assets-src/fonts/README.md). Secondary greetings occupy two lines; the generator rejects text that would need to shrink below 16 px.
- The OBJ uses V=1 at the top. The MTR object entries request `flipTextureV` to convert to image coordinates. Both broad faces read left to right.

## Preview and package

From the repository root with Pillow 11.3.0 (and NumPy for preview only):

```sh
python3 scripts/totems/preview_totems.py
# After reviewing build/preview/totems-{welcome,border}.png:
python3 scripts/totems/build_pack.py
python3 scripts/totems/build_pack.py --check --zip
```

The preview uses `scripts/preview/preview.py` to draw the source OBJ quads, not Minecraft lighting or the MTR renderer. `--check` regenerates in a temporary directory and checks the file list, metadata, geometry and image pixels. `--zip` packages only verified files with fixed timestamps and prints the SHA-256. The optional ZIP is separate from the Prism import.

## Placement check

1. In a disposable Core jump-box instance (Forge 1.20.1, MTR 4.0.5), put `build/resourcepacks/borderlink-totems-<version>.zip` in `resourcepacks/` and enable it. Leave three clear blocks above a solid floor.
2. Place MTR's **Decoration Object**, open its object selector and choose **France welcome totem**. Place **France border totem** beside it. Use default transforms.
3. At player height, check that both stand on the floor, reach three blocks high, show the flag above the lettering and read correctly from both sides. Check the thin edges from an angle. Remove the objects before disabling the pack.

Native placement and native-speaker review are not established by the offline previews.
