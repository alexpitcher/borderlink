# Main-menu panorama (#138)

`resourcepacks/borderlink-menu/` replaces only the six title-screen panorama images (`minecraft:textures/gui/title/background/panorama_0..5.png`). Vanilla's buttons, layout, logo, splash text, overlay, music and font are unchanged. The modpack carries it and its first-run `options.txt` enables it, so a new instance opens on it. It is the only BorderLink pack on by default. Turn it off in Options → Resource Packs to get the vanilla background back.

## The scene

The scene is a sunset border station: an island platform between two MTR 3D tracks. It also has:
- a canopy;
- overhead line equipment and sector markers from `borderlink-railway`;
- a UK welcome totem from `borderlink-totems`;
- a border hall of five real BorderLink checkpoint prefab lanes (one staffed), with French, UK, German and Belgian flags in front;
- generated hills with oak and birch trees.

Nothing here is a real place.

![faces](../evidence/menu-panorama/faces.png)

## Regenerating

The scene is built in code by the dev-only `src/gametest/java/.../dev/PanoramaShowcase.java`. The faces are captured by Minecraft's own panorama grabber, which renders exactly the cube faces the title screen uses.

1. Put the `borderlink-railway` and `borderlink-totems` ZIPs from `python3 scripts/packs/build_zips.py` in `run/resourcepacks/`, and enable them in `run/options.txt`.
2. Run `./gradlew runClient -Ppanorama` (fresh `run/saves`). It builds the world, waits for chunks, and writes `run/screenshots/panorama_0..5.png` at 1024×1024.
3. Copy those six files into `resourcepacks/borderlink-menu/assets/minecraft/textures/gui/title/background/`.
4. Run `python3 modpack/build_mrpack.py --refresh`.

To check the result, run `./gradlew runClient -Ppanorama=2` with only `borderlink-menu` enabled. It opens on the real title screen, captures it, presses Singleplayer and its Cancel/Back button, then Options and Done, and logs that each returns to the title screen.

## Verified on the Core jump box (14 December 2026)

Test environment: Minecraft 1.20.1, Forge 47.4.28, MTR 4.0.5, Mesa llvmpipe.
- **Phase 1:** the scene built in about 5 s, the client held MTR's 6 rails, and all six faces were saved.
- **Phase 2:** with the pack enabled, the title screen shows the station. Singleplayer opened the create-world screen (there were no saves), and Cancel returned to the title screen. Options opened, and Done returned to the title screen.

| Title screen | Back on the title after Options |
|---|---|
| ![title](../evidence/menu-panorama/menu_title.png) | ![again](../evidence/menu-panorama/menu_title_again.png) |

Not checked: a Prism import of the rebuilt `.mrpack`, shaders on the title screen (Oculus does not apply there), other window sizes, and GUI scales other than 2.

## Content note

The images are in-game renders. They contain Minecraft's block textures and MTR's rail and platform textures as drawn by the game, plus BorderLink's own models. See `docs/assets/public-release-audit.md`.
