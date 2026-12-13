# BorderLink modpack (Prism Launcher, local single-player)

`BorderLink-0.1.0-alpha1.mrpack`: a client pack for **local single-player** on Forge 1.20.1 (47.4.28), following the Minecraft
Train 3.0 plan in `coldaisle-infra` (`plans/minecraft-train-3.md`, merged in PR 643) plus BorderLink. No server files.

## Install
Prism Launcher → **Add Instance → Import** → choose the `.mrpack`. Prism downloads Minecraft, Forge and every third-party file
(each verified against the SHA hashes in `third-party.json`) and unpacks the BorderLink jar. Needs Java 17; on Apple Silicon use an
arm64 Java 17. Then create a **Creative** world (the plan's mode; Schematicannon works there).

## Contents
BorderLink jar: built from main at `84c6d75` (immigration system, distant MTR tiles). It does **not** include the passenger
booklet/terminal work (issue #8). The rest, with the status the plan gives each item:

| Purpose | File | Plan status | Type |
|---|---|---|---|
| Minecraft Transit Railway | `MTR-forge-4.0.5+1.20.1.jar` | baseline | mod |
| Create (Schematicannon) | `create-1.20.1-6.0.8.jar` | baseline | mod |
| Modrinth marks this file beta | `MSD-forge-1.20.1-4.0.5-1.4.5.jar` | planned | mod |
| Joban Client Mod | `JCM-forge-2.3.0+1.20.1.jar` | planned | mod |
| Create: Pattern Schematics | `create_pattern_schematics-1.3.3.jar` | planned | mod |
| WorldEdit 7.2.15 is the newest 1.20.1 Forge file on Modrinth | `worldedit-mod-7.2.15.jar` | planned | mod |
| profiling | `spark-1.10.53-forge.jar` | planned | mod |
| memory/startup | `modernfix-forge-5.28.9+mc1.20.1.jar` | candidate | mod |
| memory | `ferritecore-6.0.1-forge.jar` | candidate | mod |
| rendering; plan says test with MTR/Create | `embeddium-0.3.31+mc1.20.1.jar` | candidate | mod |
| client map | `xaeroworldmap-forge-1.20.1-1.47.0.jar` | candidate | mod |
| London Underground infrastructure; plan: MTR API check | `MTR-London-Underground-Addon-forge-2.2.4+1.20.1.jar` | candidate | mod |
| Tube stock (beta); gives the metro class | `MTR-London-Underground-Trains-forge-1.0.5-beta.3+1.20.1.jar` | candidate | mod |
| intercity | `IET Pack v1.0.zip` | candidate | resource pack |
| international high-speed | `BR_Class_373_TGV_TMST_MTR4.zip` | candidate | resource pack |
| regional/intercity | `Class 180 MTR4.zip` | candidate | resource pack |
| commuter EMU (hotfix file) | `mtr4_great_british_railways_387_pack_hotfix.zip` | candidate | resource pack |
| tram | `Manchester_MetroLink_M5000.zip` | candidate | resource pack |
| tram appearance | `Modular Tram Tracks.zip` | candidate | resource pack |

### Deliberately not included
- **gwr387mtr4**: no file tagged 1.20.1 on Modrinth
- **upyW0R5C (Class 323 / 157)**: no file tagged 1.20.1 on Modrinth
- **worldtrampack**: the stable 1.2.5f file requires Nemo's Transit Expansion, which the plan does not list; 2.0.0 is alpha
- **jei**: Modrinth lists MezzConfig as a required dependency of the current file; not understood, so left out rather than guessed
- **Create Schematic Preflight, Building Wands, Oculus, Simple Voice Chat, Sound Physics, Chunky, road/urban packs, Ollie's candidates**: plan marks them candidate/optional or without an exact project; not forced into the first playable pack

The plan says the first pack should not contain every candidate; this one is baseline + planned + the lowest-risk candidates, with
one fleet item each for intercity, regional/commuter, international high-speed, metro and tram.

## Recommended settings on a Mac (Instance → Settings → Java; an `.mrpack` cannot carry them)
- Memory: 1024 MB min, **6144 MB max on a 16 GB Mac** (4096 on 8 GB). Create plus MTR plus many mods needs more than vanilla.
- JVM arguments: `-XX:+UseG1GC -XX:MaxGCPauseMillis=50 -XX:+DisableExplicitGC -XX:+ParallelRefProcEnabled -XX:G1HeapRegionSize=8M`
- The pack ships `options.txt` (render distance 10, 120 fps cap, the train resource packs enabled). Prism only applies it if the
  instance has no `options.txt` yet.

## Status (honest)
- **Nothing here has been launched.** The pack has not been imported into Prism, not run on a Mac, and the combination was never
  booted. The plan's own acceptance gates (combined boot, MTR/Create together, fleet doors/models, TPS) are all still open.
- Known flags from the sources: Station Decoration and London Underground Trains are marked beta on Modrinth; The Tube needs an MTR
  API check per the plan; Embeddium must be tested against MTR and Create (remove its jar first if rendering looks wrong).
- Resource packs were enabled by name; whether each loads its trains correctly in MTR 4.0.5 is untested.
- Modrinth-only: files that exist only on CurseForge (the plan's other candidates) could not be hash-pinned here.

## Licences
BorderLink: All Rights Reserved (no licence chosen). Create: Create Mod License. MTR, Station Decoration, JCM, Pattern Schematics,
FerriteCore, The Tube: MIT. WorldEdit and spark: GPL-3.0. ModernFix, Embeddium: LGPL-3.0. Xaero's World Map: all rights
reserved. London Underground Trains: CC-BY-4.0. Several train packs: CC-BY-NC-SA or CC-BY-SA, IET Pack GPL-3.0. Nothing third-party is
redistributed from this repository: the launcher downloads each file from Modrinth.

## Rebuild
```
python3 modpack/build_mrpack.py --resolve        # (network) pin pack.json into third-party.json; fails on any missing version
./gradlew build
python3 modpack/build_mrpack.py                  # deterministic .mrpack from third-party.json and the built jar
```
Bump `PACK_VERSION` in the script for a new pack release.
