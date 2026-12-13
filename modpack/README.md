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

| Purpose / note | File | Plan status | Type | Size |
|---|---|---|---|---|
| BorderLink (built from main `84c6d75`) | `borderlink-0.1.0.jar` | this repo | mod | 0.4 MB |
| Minecraft Transit Railway | `MTR-forge-4.0.5+1.20.1.jar` | baseline | mod | 84.6 MB |
| Create (Schematicannon) | `create-1.20.1-6.0.8.jar` | baseline | mod | 19.2 MB |
| Modrinth marks this file beta | `MSD-forge-1.20.1-4.0.5-1.4.5.jar` | planned | mod | 8.0 MB |
| Joban Client Mod | `JCM-forge-2.3.0+1.20.1.jar` | planned | mod | 25.5 MB |
| Create: Pattern Schematics | `create_pattern_schematics-1.3.3.jar` | planned | mod | 0.2 MB |
| WorldEdit 7.2.15 is the newest 1.20.1 Forge file on Modrinth | `worldedit-mod-7.2.15.jar` | planned | mod | 5.8 MB |
| profiling | `spark-1.10.53-forge.jar` | planned | mod | 3.1 MB |
| memory/startup | `modernfix-forge-5.28.9+mc1.20.1.jar` | candidate | mod | 1.0 MB |
| memory | `ferritecore-6.0.1-forge.jar` | candidate | mod | 0.1 MB |
| rendering; plan says test with MTR/Create | `embeddium-0.3.31+mc1.20.1.jar` | candidate | mod | 1.3 MB |
| client map | `xaeroworldmap-forge-1.20.1-1.47.0.jar` | candidate | mod | 1.4 MB |
| London Underground infrastructure; plan: MTR API check | `MTR-London-Underground-Addon-forge-2.2.4+1.20.1.jar` | candidate | mod | 63.8 MB |
| Tube stock (beta); gives the metro class | `MTR-London-Underground-Trains-forge-1.0.5-beta.3+1.20.1.jar` | candidate | mod | 357.2 MB |
| intercity | `IET Pack v1.0.zip` | candidate | resource pack | 2.9 MB |
| international high-speed | `BR_Class_373_TGV_TMST_MTR4.zip` | candidate | resource pack | 101.8 MB |
| regional/intercity | `Class 180 MTR4.zip` | candidate | resource pack | 101.8 MB |
| commuter EMU (hotfix file) | `mtr4_great_british_railways_387_pack_hotfix.zip` | candidate | resource pack | 1.4 MB |
| tram | `Manchester_MetroLink_M5000.zip` | candidate | resource pack | 132.2 MB |
| tram appearance | `Modular Tram Tracks.zip` | candidate | resource pack | 1.5 MB |
| MezzConfig, required by JEI per Modrinth (file tagged beta) | `mezz_config-1.20.1-forge-0.7.3.jar` | dependency | mod | 0.4 MB |
| Just Enough Items | `jei-1.20.1-forge-15.75.0.244.jar` | candidate | mod | 6.6 MB |
| pre-generate chunks | `Chunky-1.3.146.jar` | candidate | mod | 0.3 MB |
| MTR France Addon (~140 MB) | `mtrfranceaddon-forge-2.0.1+1.20.1.jar` | candidate | mod | 139.8 MB |
| British Transport Addon (beta, ~60 MB) | `BTA-forge-1.0.0-beta.3+1.20.1.jar` | candidate | mod | 60.0 MB |
| Ultra Metro Decorations (beta, ~29 MB) | `UMD0.8.0-BETA-1.20.1-FORGE.jar` | candidate | mod | 28.6 MB |
| Filters API, required by Tianjin Metro per Modrinth | `filters-forge-1.1.0+1.20.1.jar` | dependency | mod | 0.0 MB |
| Tianjin Metro (Modrinth marks alpha) | `Tianjin-Metro-1.1.2.261117+1.20.1.jar` | candidate | mod | 13.7 MB |
| MTR Renfe Addon | `MTR-Renfe-Addon-forge-4.0.2-hotfix.1V+1.20.1.jar` | candidate | mod | 5.9 MB |
| Russian Metro Addon | `MTR-Russian-Metro-Addon-forge-4.0.0-2.0.0+1.20.1.jar` | candidate | mod | 1.2 MB |
| Metro Deco | `metro_deco-1.2.2.jar` | candidate | mod | 0.2 MB |
| Saro's Road Signs (road/urban pack candidate) | `Saros-Road-Signs-Forge-1.20.1-4.17.jar` | candidate | mod | 2.8 MB |
| Eurostar 345 | `Eurostar_345.zip` | candidate | resource pack | 0.7 MB |
| Class 67 (~44 MB) | `MTR4_BR_Class_67.zip` | candidate | resource pack | 44.3 MB |
| Mark 2 coaches for the HST/Class 67 set | `MTR_BRMark_srt_4.0_251214.zip` | candidate | resource pack | 23.6 MB |
| UK train announcements (Custom World Project extension) | `CWP Extension - Announcements.zip` | candidate | resource pack | 5.4 MB |

### Deliberately not included
- **gwr387mtr4 / upyW0R5C (GWR 387 original, Class 323/157)**: no file tagged 1.20.1 on Modrinth (the GWR 387 pack and Class 387 are covered by other included files)
- **worldtrampack**: stable 1.2.5f requires Nemo's Transit Expansion, which Modrinth flags incompatible with several included packs (Eurostar 373, Class 180, London Underground Trains, The Tube); 2.0.0 is alpha
- **Nemo's Transit Expansion**: flagged incompatible by Modrinth with several included items
- **Oculus**: shader mod, plan lists it optional; limited on macOS OpenGL 4.1 and was not tested here
- **Simple Voice Chat, Sound Physics Remastered**: multiplayer/audio extras; no value in local single-player (SVC is all-rights-reserved)
- **Create Schematic Preflight, Realistic Elevators and Escalators, Mishang, Class 323**: no matching 1.20.1 project found on Modrinth by search
- **Building Wands, TrafficCraft, JINZAI, CityCraft and other road/urban packs**: exist on Modrinth but are not named with exact projects in the plan; not added untested
- **MTR European Project**: is a Modrinth modpack (.mrpack), not a mod; its pieces are not unpacked here
- **CurseForge-only items**: cannot be hash-pinned without a CurseForge API key

The first pack was meant to avoid every candidate; the owner asked for as much of the plan as can be pinned, so this one is baseline + planned + every plan candidate that has an exact 1.20.1 file on Modrinth. Total third-party download is about 0.4 GB, mostly the MTR France Addon (140 MB) and Class 67 (44 MB) -- expect a long first import.

## Recommended settings on a Mac (Instance → Settings → Java; an `.mrpack` cannot carry them)
- Memory: 1024 MB min, **6144 MB max on a 16 GB Mac** (4096 on 8 GB). Create plus MTR plus many mods needs more than vanilla.
- JVM arguments: `-XX:+UseG1GC -XX:MaxGCPauseMillis=50 -XX:+DisableExplicitGC -XX:+ParallelRefProcEnabled -XX:G1HeapRegionSize=8M`
- The pack ships `options.txt` (render distance 10, 120 fps cap, the train resource packs enabled). Prism only applies it if the
  instance has no `options.txt` yet.

## Status (honest)
Tested by launching the real Forge 1.20.1-47.4.28 client from this pack's exact file set and `options.txt` (portablemc, Java 17,
Linux container, software OpenGL, offline user, 5 GB heap). **This is not Prism and not a Mac.**
- Passed: client boots to the main menu with every mod loaded (~31 s on software GL); a Creative world creates, saves, quits and reloads
  from disk; the BorderLink Passport item renders; MTR Railway Dashboard opens; Create blocks and Schematicannon place and render; MTR
  platform and cargo blocks place; JEI, Embeddium and ModernFix load beside MTR and Create with no crash; all 10 fleet/announcement
  resource packs are enabled after startup.
- Fixed because of testing: Minecraft 1.20.1 silently removed 5 of 6 packs (their `pack_format` is 6-9 or 22, not 15) from `options.txt`. The pack now
  also writes `incompatibleResourcePacks` for exactly the mismatched packs. Listing a *compatible* pack there makes Minecraft drop it, so the list is computed
  from each pack's measured `pack_format` (recorded in `pack.json`). On first launch Prism applies this only if the instance has no `options.txt`.
- Known upstream defects seen in the log (not fixed here): British Transport Addon 1.0.0-beta.3 has 36 broken block models (angled 22.5/45/67.5
  variants: "Missing origin"); MTR 4.0.5 has two loot tables referencing items that do not exist (`train_cargo_loader/unloader` drop
  nothing); a mod ships a Mixin config without `minVersion` (log noise); Saro's Road Signs and Metro Deco reference missing tag entries.
- Create's Flywheel fell back from its instancing backends to "off" in the container because software Mesa lacks the needed GLSL;
  macOS OpenGL 4.1 may do the same. Moving contraptions are still drawn by vanilla rendering; not verified on a Mac.
- Not tested: Prism import, any Mac or Apple Silicon run, trains actually running (no line, depot or train was built), each fleet pack's
  trains and doors, performance and TPS, long sessions, the 8 GB memory settings, JCM and Station Decoration blocks in use, Xaero's map in a world,
  audio (the container has none).
- Version conflicts Modrinth declares are listed above; the pack avoids Nemo's Transit Expansion, so the 373/180/Tube set it flags is consistent.
- Modrinth-only: CurseForge-only items could not be hash-pinned here.

## Licences
BorderLink: All Rights Reserved (no licence chosen). Create: Create Mod License. MTR, Station Decoration, JCM, Pattern Schematics,
FerriteCore, The Tube: MIT. WorldEdit and spark: GPL-3.0. ModernFix, Embeddium: LGPL-3.0. Xaero's World Map: all rights
reserved. London Underground Trains: CC-BY-4.0. Several train packs: CC-BY-NC-SA or CC-BY-SA, IET Pack GPL-3.0. Added in this revision: JEI, MezzConfig (licence: see its Modrinth page), France/British Transport/Ultra Metro/Tianjin/Metro Deco add-ons MIT; Chunky GPL-3.0;
Russian Metro LGPL-3.0; MTR Renfe Addon custom licence; Saro's Road Signs and the UK announcements extension all rights reserved; Eurostar 345 CC-BY-ND-4.0; Class 67 and Mark 2 CC-BY-NC-SA. Check each project page before reuse. Nothing third-party is
redistributed from this repository: the launcher downloads each file from Modrinth.

## Rebuild
```
python3 modpack/build_mrpack.py --resolve        # (network) pin pack.json into third-party.json; fails on any missing version
./gradlew build
python3 modpack/build_mrpack.py                  # deterministic .mrpack from third-party.json and the built jar
```
Bump `PACK_VERSION` in the script for a new pack release.
