# Resource-pack load check in a real MTR + JCM client (14 December 2026)

What it is: the real Minecraft 1.20.1 / Forge 47.4.28 dev client, with MTR 4.0.5 and Joban Client Mod 2.3.0 loaded (the pinned versions of
`modpack/pack.json`), started on the dedicated test box (Windows, software GL) with a set of resource packs selected, a fresh world, and
then asked what MTR and JCM actually loaded. Not a screenshot test: it reads the loaders' own registries after the resource reload.

Output (trimmed): `load-check-log.txt`.

## What it asked

- `org.mtr.mod.client.CustomResourceLoader.iterateVehicles(TRAIN)` for the train vehicles MTR registered;
- `CustomResourceLoader.getSortedSignIds()` for the signs (the list the sign brush offers) and, for each sign in `borderlink-mtr-signs`,
  whether its `textureResource` resolves in the resource manager;
- `com.lx862.jcm.mod.data.pids.PIDSManager.getBuiltInPresets()/getCustomPresets()` (by reflection) for JCM's PIDS presets.

The harness was a ~40-line throwaway step added to a disposable copy of `BoothShowcase` (never committed), JCM added to that copy's runtime classpath
with `fg.deobf` the same way MTR is. Packs were put in `run/resourcepacks` and selected in `options.txt`, with `incompatibleResourcePacks` listing only
the packs whose `pack_format` is not 15, exactly as `modpack/build_mrpack.py` writes it (listing a compatible pack there makes Minecraft drop it).

## Results

| Check | Result |
|---|---|
| Train vehicles, baseline (MTR only) | 378 |
| Train vehicles with the candidate packs | 419 (+41: Class 195 24, Class 231 4, Class 745/755 3 + 1, Class 755 5, CRH3C 4) |
| `borderlink-mtr-signs` in MTR's sign list | 318 of 318, none missing; 460 signs in total |
| Sign textures that do not resolve | 0 |
| JCM custom PIDS presets, `borderlink-pids` **before** the fix | **0 of 8** (the definition file was in the pack's own namespace, which JCM does not read) |
| JCM custom PIDS presets, `borderlink-pids` after the fix | **8 of 8**, no script errors |
| UK LED PIDS (CC BY 4.0) | 2 presets load (`uk_led_1a`, `uk_led_1a_white`), no errors |
| SNCF PIDS 0.2 | 6 of 7 presets load; `SNCF_INFORMATION_DISPLAY` fails: its script includes `jsblock:sncf/scripts/utils/trains_types.js`, which the pack does not contain |

## What this does not show

One run, vanilla rendering. No sign or PIDS block was placed or looked at, no train ran, no real service data reached a board. Loading without errors is
a necessary condition for all of those, not proof of them.
